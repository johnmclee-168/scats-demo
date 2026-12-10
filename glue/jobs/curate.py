"""Glue job (Glue 5, PySpark): raw/ JSON + landing/ daily files -> curated Iceberg tables.

Only orchestration lives here; every business rule is a tested pure function in scats_glue.transform.
Steps: read new raw objects (job bookmark) -> parse/validate -> quarantine bad rows -> dedupe on
eventId -> MERGE new minutes into detector_minute -> recompute 15-minute intervals (with quality
flags) and site_hourly for every affected detector-day from the full minute table -> reconcile the
day with the daily files -> Glue Data Quality. Every write is a MERGE, so replays and late data are
idempotent (ADR-003, ADR-008).

Job parameters: --LAKE_BUCKET, --DATABASE, --DATE (yyyy-mm-dd; the day to reconcile), --DQ_RULESET_S3.
Runs only on AWS Glue (awsglue is not installable locally); see tests/ for the logic.
"""

import json
import sys
from datetime import UTC, datetime, timedelta

from awsglue.context import GlueContext
from awsglue.dynamicframe import DynamicFrame
from awsglue.job import Job
from awsglue.utils import getResolvedOptions
from awsgluedq.transforms import EvaluateDataQuality
from pyspark.context import SparkContext

from scats_glue import transform as t

args = getResolvedOptions(sys.argv, ["JOB_NAME", "LAKE_BUCKET", "DATABASE", "DATE", "DQ_RULESET_S3"])
sc = SparkContext()
glue = GlueContext(sc)
spark = glue.spark_session
job = Job(glue)
job.init(args["JOB_NAME"], args)

bucket, db = args["LAKE_BUCKET"], args["DATABASE"]
day = args["DATE"] or (datetime.now(UTC) - timedelta(days=1)).strftime("%Y-%m-%d")  # default: yesterday (UTC)
run_id = f"{args['JOB_NAME']}-{datetime.now(UTC):%Y%m%dT%H%M%S}"
t.day_bounds(day)  # validates DATE (yyyy-mm-dd) before it is used in SQL

# Curated Iceberg tables (created once; partitioned by date and region, ADR-003).
DDL = {
    "detector_minute": "detector_id string, site_id string, region string, interval_start timestamp, date date, "
    "volume bigint, occupancy_pct double, event_id string",
    "detector_interval": "detector_id string, site_id string, region string, interval_start timestamp, date date, "
    "volume bigint, occupancy_pct double, samples int, quality_flag string, source string",
    "site_hourly": "site_id string, region string, hour_start timestamp, date date, volume bigint, mean_ds double, "
    "congestion_index double",
    "reconciliation": "site_id string, region string, date date, stream_volume bigint, file_volume bigint, "
    "difference bigint, status string",
    "dq_result": "run_id string, rule string, passed boolean, rows_checked bigint, rows_failed bigint, "
    "evaluated_at timestamp",
}
PARTITIONS = {
    "detector_minute": "date, region",
    "detector_interval": "date, region",
    "site_hourly": "date, region",
    "reconciliation": "date",
}
for table, columns in DDL.items():
    partition = f" PARTITIONED BY ({PARTITIONS[table]})" if table in PARTITIONS else ""
    spark.sql(f"CREATE TABLE IF NOT EXISTS glue_catalog.{db}.{table} ({columns}) USING iceberg{partition}")


def merge(rows_df, table, keys):
    """Idempotent upsert into an Iceberg table (replays and late data update rows, ADR-003)."""
    if rows_df.rdd.isEmpty():
        return
    rows_df.createOrReplaceTempView("incoming")
    on = " AND ".join(f"t.{k} = s.{k}" for k in keys)
    spark.sql(
        f"MERGE INTO glue_catalog.{db}.{table} t USING incoming s ON {on} "
        "WHEN MATCHED THEN UPDATE SET * WHEN NOT MATCHED THEN INSERT *"
    )


# Known detectors and strategic flags come from the configuration snapshot exported by site-api.
config_rows = spark.read.json(f"s3://{bucket}/config/detectors.json").collect()
known = {r["detector_id"] for r in config_rows}
strategic = {r["detector_id"] for r in config_rows if r["is_strategic"]}
known_b, strategic_b = sc.broadcast(known), sc.broadcast(strategic)

# 1. Raw lines since the last run (bookmark on the S3 source).
raw = glue.create_dynamic_frame.from_options(
    connection_type="s3",
    connection_options={"paths": [f"s3://{bucket}/raw/"], "recurse": True},
    format="text",
    transformation_ctx="raw",
).toDF()
lines = raw.rdd.map(lambda r: r[0])


def split_partition(it):
    valid, bad = t.split_raw(list(it), known_b.value)
    for v in valid:
        yield ("ok", v)
    for b in bad:
        yield ("bad", {"source": b.source, "reason": b.reason, "payload": b.payload})


parsed = lines.mapPartitions(split_partition).cache()
counts = parsed.filter(lambda kv: kv[0] == "ok").map(lambda kv: (kv[1]["eventId"], kv[1])).reduceByKey(lambda a, b: a)
quarantine = parsed.filter(lambda kv: kv[0] == "bad").map(lambda kv: kv[1])

# 2. Every new minute is merged into detector_minute first (idempotent: replays and late events
#    update the same keys). Then each affected detector-day is recomputed from the FULL minute table,
#    so a bucket is never overwritten with a partial batch (bookmarks only see new raw objects).
minute_rows = counts.map(
    lambda kv: {
        "detector_id": kv[1]["detectorId"],
        "site_id": kv[1]["siteId"],
        "region": kv[1]["regionId"],
        "interval_start": kv[1]["intervalStart"],
        "date": kv[1]["intervalStart"].date(),
        "volume": kv[1]["volume"],
        "occupancy_pct": float(kv[1]["occupancyPct"]),
        "event_id": kv[1]["eventId"],
    }
)
# 2b. Daily files for DATE (reconciled with the stream totals in 4b).
files = sc.wholeTextFiles(f"s3://{bucket}/landing/region=*/date={day}/*.csv").collect()
file_rows, file_bad = [], []
for path, text in files:
    rows, bad = t.parse_daily_csv(text, path)
    file_rows += rows
    file_bad += [{"source": b.source, "reason": b.reason, "payload": b.payload} for b in bad]
file_totals = {}
for r in file_rows:
    key = (r["site_id"], r["region"], r["date"])
    file_totals[key] = file_totals.get(key, 0) + r["volume"]


minute_df = spark.createDataFrame(minute_rows) if not minute_rows.isEmpty() else None
if minute_df is not None:
    merge(minute_df, "detector_minute", ["detector_id", "interval_start"])
    minute_df.select("detector_id", "date").distinct().createOrReplaceTempView("affected")
    full_minutes = spark.sql(
        f"SELECT m.* FROM glue_catalog.{db}.detector_minute m JOIN affected a "
        "ON m.detector_id = a.detector_id AND m.date = a.date"
    ).rdd.map(lambda r: r.asDict())
    by_detector_day = full_minutes.map(
        lambda m: (
            m["detector_id"],
            {
                "siteId": m["site_id"],
                "regionId": m["region"],
                "intervalStart": m["interval_start"].replace(tzinfo=UTC),
                "volume": m["volume"],
                "occupancyPct": m["occupancy_pct"],
            },
        )
    ).groupByKey()
    intervals = by_detector_day.flatMap(lambda kv: t.detector_intervals(kv[0], list(kv[1]))).cache()
    intervals_df = spark.createDataFrame(intervals)
    merge(intervals_df, "detector_interval", ["detector_id", "interval_start"])
    # 3. Site-hourly rows for the affected days, from the full interval table.
    affected_days = [r["date"] for r in spark.sql("SELECT DISTINCT date FROM affected").collect()]
    day_list = ",".join(f"DATE '{d}'" for d in affected_days)
    day_intervals = spark.sql(f"SELECT * FROM glue_catalog.{db}.detector_interval WHERE date IN ({day_list})").rdd.map(
        lambda r: r.asDict()
    )
    site_hourly = (
        day_intervals.map(lambda i: ((i["site_id"], i["region"], t.hour_start(i["interval_start"])), i))
        .groupByKey()
        .map(lambda kv: t.site_hour(kv[0][0], kv[0][1], kv[0][2], list(kv[1]), strategic_b.value))
    )
    merge(spark.createDataFrame(site_hourly), "site_hourly", ["site_id", "hour_start"])
else:
    intervals_df = spark.createDataFrame([], "detector_id string")

# 4b. Reconciliation for DATE uses the full curated table, not just this batch.
stream_totals = {
    (r["site_id"], r["region"], r["date"]): r["volume"]
    for r in spark.sql(
        f"SELECT site_id, region, date, sum(volume) AS volume FROM glue_catalog.{db}.detector_interval "
        f"WHERE date = DATE '{day}' GROUP BY site_id, region, date"
    ).collect()
}
reconciliation = t.reconcile(stream_totals, file_totals) if file_totals else []
if reconciliation:
    merge(spark.createDataFrame(reconciliation), "reconciliation", ["site_id", "date"])

# 5. Quarantine (never silently dropped).
bad_rows = quarantine.collect() + file_bad
if bad_rows:
    dt = datetime.now(UTC)
    body = "\n".join(json.dumps(b) for b in bad_rows)
    sc.parallelize([body], 1).saveAsTextFile(f"s3://{bucket}/quarantine/dt={dt:%Y-%m-%d}/run={run_id}")

# 6. Glue Data Quality on the curated intervals; results go to dq_result and CloudWatch.
ruleset = "".join(spark.read.text(args["DQ_RULESET_S3"]).rdd.map(lambda r: r[0] + "\n").collect())
dq = EvaluateDataQuality.apply(
    frame=DynamicFrame.fromDF(intervals_df, glue, "intervals"),
    ruleset=ruleset,
    publishing_options={
        "dataQualityEvaluationContext": "curated_intervals",
        "enableDataQualityCloudWatchMetrics": True,
    },
).toDF()
results = [
    {
        "run_id": run_id,
        "rule": r["Rule"],
        "passed": r["Outcome"] == "Passed",
        "rows_checked": intervals_df.count(),
        "rows_failed": len(bad_rows),
        "evaluated_at": datetime.now(UTC) - timedelta(seconds=0),
    }
    for r in dq.collect()
]
if results:
    merge(spark.createDataFrame(results), "dq_result", ["run_id", "rule"])

job.commit()
