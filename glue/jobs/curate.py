"""Glue job (Glue 5, PySpark): raw/ JSON + landing/ daily files -> curated Iceberg tables.

Only orchestration lives here; every business rule is a tested pure function in scats_glue.transform.
Steps: read new raw objects (job bookmark) -> parse/validate -> quarantine bad rows -> dedupe on
eventId -> 15-minute detector intervals with quality flags -> site_hourly -> reconcile with the
daily files -> MERGE INTO Iceberg (idempotent for replays and late data) -> Glue Data Quality.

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

bucket, db, day = args["LAKE_BUCKET"], args["DATABASE"], args["DATE"]
run_id = f"{args['JOB_NAME']}-{datetime.now(UTC):%Y%m%dT%H%M%S}"
day_start, day_end = t.day_bounds(day)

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

# 2. 15-minute intervals per detector (quality flags need each detector's ordered minutes).
by_detector = counts.map(lambda kv: (kv[1]["detectorId"], kv[1])).groupByKey()
intervals = by_detector.flatMap(lambda kv: t.detector_intervals(kv[0], list(kv[1]))).cache()

# 3. Site-hourly rows.
by_site_hour = intervals.map(lambda i: ((i["site_id"], i["region"], t.hour_start(i["interval_start"])), i)).groupByKey()
site_hourly = by_site_hour.map(lambda kv: t.site_hour(kv[0][0], kv[0][1], kv[0][2], list(kv[1]), strategic_b.value))

# 4. Daily files for DATE, reconciled with the stream totals for the same day.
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
stream_totals = dict(
    intervals.filter(lambda i: day_start <= i["interval_start"] < day_end)
    .map(lambda i: ((i["site_id"], i["region"], i["date"]), i["volume"]))
    .reduceByKey(lambda a, b: a + b)
    .collect()
)
reconciliation = t.reconcile(stream_totals, file_totals) if file_totals else []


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


intervals_df = spark.createDataFrame(intervals)
merge(intervals_df, "detector_interval", ["detector_id", "interval_start"])
merge(spark.createDataFrame(site_hourly), "site_hourly", ["site_id", "hour_start"])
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
