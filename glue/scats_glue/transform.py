"""Business rules of the data lake as pure functions (no Spark, no AWS), so they are unit-tested.

The Glue job (jobs/curate.py) only distributes these functions with Spark and writes Iceberg tables.
Raw input is the bridge's newline-delimited JSON (bridge/.../EventJson.java); daily files are the
simulator's CSV (simulator/.../DailyTotals.java).
"""

from __future__ import annotations

import csv
import io
import json
from collections.abc import Iterable
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta

EVENT_TYPES = {"DetectorCount", "CycleReport", "ControllerEvent", "Heartbeat"}
DAILY_HEADER = ["region_id", "site_id", "detector_id", "interval_start", "interval_seconds", "volume", "occupancy_pct"]
FAULT_RUN = 10  # identical or zero readings in a row before a detector is STUCK or DEAD
DS_CAP = 1.5


class BadRecord(ValueError):
    """A record that cannot be used; it goes to quarantine/ with this reason."""


@dataclass(frozen=True)
class Quarantined:
    source: str
    reason: str
    payload: str


def parse_ts(value: str) -> datetime:
    """ISO-8601 to an aware UTC datetime (accepts a trailing Z)."""
    try:
        ts = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except (AttributeError, ValueError) as e:
        raise BadRecord(f"bad timestamp: {value!r}") from e
    if ts.tzinfo is None:
        raise BadRecord(f"timestamp without time zone: {value!r}")
    return ts.astimezone(UTC)


def parse_raw_line(line: str) -> dict:
    """Parses one raw JSON line and normalises timestamps; raises BadRecord."""
    try:
        rec = json.loads(line)
    except json.JSONDecodeError as e:
        raise BadRecord("not JSON") from e
    if not isinstance(rec, dict) or rec.get("eventType") not in EVENT_TYPES:
        raise BadRecord("unknown eventType")
    for field in ("eventId", "siteId", "regionId", "eventTime"):
        if not rec.get(field):
            raise BadRecord(f"missing {field}")
    rec["eventTime"] = parse_ts(rec["eventTime"])
    if rec["eventType"] == "DetectorCount":
        rec["intervalStart"] = parse_ts(rec.get("intervalStart", ""))
    return rec


def validate_count(rec: dict, known_detectors: set[str]) -> list[str]:
    """Data-quality reasons for a DetectorCount (empty list = valid)."""
    reasons = []
    if rec.get("detectorId") not in known_detectors:
        reasons.append("unknown detector")
    if rec.get("intervalSeconds") != 60:
        reasons.append("intervalSeconds must be 60")
    volume = rec.get("volume")
    if not isinstance(volume, int) or volume < 0:
        reasons.append("volume must be a non-negative integer")
    occ = rec.get("occupancyPct")
    if not isinstance(occ, int | float) or not 0 <= occ <= 100:
        reasons.append("occupancyPct must be between 0 and 100")
    return reasons


def split_raw(lines: Iterable[str], known_detectors: set[str]) -> tuple[list[dict], list[Quarantined]]:
    """Parses and validates raw lines into (valid DetectorCounts, quarantined). Other types are skipped."""
    valid, bad = [], []
    for line in lines:
        if not line.strip():
            continue
        try:
            rec = parse_raw_line(line)
        except BadRecord as e:
            bad.append(Quarantined("raw", str(e), line))
            continue
        if rec["eventType"] != "DetectorCount":
            continue
        reasons = validate_count(rec, known_detectors)
        if reasons:
            bad.append(Quarantined("raw", "; ".join(reasons), line))
        else:
            valid.append(rec)
    return valid, bad


def dedupe(records: Iterable[dict]) -> list[dict]:
    """Keeps the first record per eventId (at-least-once delivery upstream, ADR-008)."""
    seen, out = set(), []
    for r in records:
        if r["eventId"] not in seen:
            seen.add(r["eventId"])
            out.append(r)
    return out


def fifteen_minute_start(ts: datetime) -> datetime:
    return ts.replace(minute=ts.minute - ts.minute % 15, second=0, microsecond=0)


def quality_flags(minutes: list[tuple[datetime, int, float]]) -> dict[datetime, str]:
    """Per-minute flag for one detector's readings (any order): STUCK after FAULT_RUN identical
    non-zero occupancies in a row, DEAD after FAULT_RUN zero readings in a row, otherwise OK.
    Mirrors the status processor's DetectorHealth rule."""
    flags, same, zeros, last = {}, 0, 0, None
    for ts, volume, occ in sorted(minutes):
        zero = volume == 0 and occ == 0
        zeros = zeros + 1 if zero else 0
        same = 0 if zero else (same + 1 if occ == last else 1)
        last = occ
        flags[ts] = "DEAD" if zeros >= FAULT_RUN else "STUCK" if same >= FAULT_RUN else "OK"
    return flags


def detector_intervals(detector_id: str, counts: list[dict]) -> list[dict]:
    """15-minute rows for one detector from its (deduplicated) 1-minute counts."""
    flags = quality_flags([(c["intervalStart"], c["volume"], float(c["occupancyPct"])) for c in counts])
    buckets: dict[datetime, dict] = {}
    for c in counts:
        start = fifteen_minute_start(c["intervalStart"])
        b = buckets.setdefault(
            start, {"volume": 0, "occ": 0.0, "n": 0, "flag": "OK", "site": c["siteId"], "region": c["regionId"]}
        )
        b["volume"] += c["volume"]
        b["occ"] += float(c["occupancyPct"])
        b["n"] += 1
        if flags[c["intervalStart"]] != "OK":
            b["flag"] = flags[c["intervalStart"]]
    return [
        {
            "detector_id": detector_id,
            "site_id": b["site"],
            "region": b["region"],
            "interval_start": start,
            "date": start.date(),
            "volume": b["volume"],
            "occupancy_pct": round(b["occ"] / b["n"], 2),
            "samples": b["n"],
            "quality_flag": b["flag"],
            "source": "stream",
        }
        for start, b in sorted(buckets.items())
    ]


def degree_of_saturation(occupancy_pct: float, green_ratio: float | None = None) -> float:
    """Same simplified estimate as the status processor: occupancy fraction / green ratio, capped."""
    green = 0.5 if green_ratio is None else max(0.05, green_ratio)
    return round(min(DS_CAP, max(0.0, min(occupancy_pct, 100.0)) / 100.0 / green), 3)


def congestion_index(occupancy_pct: float, ds: float | None) -> float:
    """0..1: 60% occupancy, 40% DS (scaled by the DS cap). Same formula as insights-api's local SQL."""
    return round(min(1.0, 0.6 * occupancy_pct / 100.0 + 0.4 * (ds or 0.0) / DS_CAP), 3)


def site_hour(site_id: str, region: str, hour_start: datetime, intervals: list[dict], strategic: set[str]) -> dict:
    """One site_hourly row from the site's 15-minute detector rows in that hour."""
    volume = sum(i["volume"] for i in intervals)
    occ = sum(i["occupancy_pct"] for i in intervals) / len(intervals)
    ds_values = [degree_of_saturation(i["occupancy_pct"]) for i in intervals if i["detector_id"] in strategic]
    mean_ds = round(sum(ds_values) / len(ds_values), 3) if ds_values else None
    return {
        "site_id": site_id,
        "region": region,
        "hour_start": hour_start,
        "date": hour_start.date(),
        "volume": volume,
        "mean_ds": mean_ds,
        "congestion_index": congestion_index(occ, mean_ds),
    }


def parse_daily_csv(text: str, source: str) -> tuple[list[dict], list[Quarantined]]:
    """Daily file rows (15-minute totals); bad rows are quarantined with a reason."""
    reader = csv.reader(io.StringIO(text))
    header = next(reader, None)
    if header != DAILY_HEADER:
        return [], [Quarantined(source, "unexpected header", ",".join(header or []))]
    rows, bad = [], []
    for raw in reader:
        if not raw:
            continue
        line = ",".join(raw)
        try:
            region, site, detector, start, seconds, volume, occ = raw
            row = {
                "region": region,
                "site_id": site,
                "detector_id": detector,
                "interval_start": parse_ts(start),
                "interval_seconds": int(seconds),
                "volume": int(volume),
                "occupancy_pct": float(occ),
            }
        except (ValueError, BadRecord) as e:
            bad.append(Quarantined(source, f"unparseable row: {e}", line))
            continue
        if row["interval_seconds"] != 900 or row["volume"] < 0 or not 0 <= row["occupancy_pct"] <= 100:
            bad.append(Quarantined(source, "out of range", line))
            continue
        row["date"] = row["interval_start"].date()
        rows.append(row)
    return rows, bad


def reconcile(stream: dict[tuple, int], files: dict[tuple, int], tolerance_pct: float = 1.0) -> list[dict]:
    """Compares daily volume per (site_id, region, date) from the stream and from the daily file."""
    out = []
    for key in sorted(set(stream) | set(files)):
        site, region, day = key
        s, f = stream.get(key), files.get(key)
        if s is None:
            status = "MISSING_STREAM"
        elif f is None:
            status = "MISSING_FILE"
        elif f == 0:
            status = "MATCH" if s == 0 else "MISMATCH"
        else:
            status = "MATCH" if abs(s - f) / f * 100 <= tolerance_pct else "MISMATCH"
        out.append(
            {
                "site_id": site,
                "region": region,
                "date": day,
                "stream_volume": s,
                "file_volume": f,
                "difference": (s or 0) - (f or 0),
                "status": status,
            }
        )
    return out


def hour_start(ts: datetime) -> datetime:
    return ts.replace(minute=0, second=0, microsecond=0)


def day_bounds(day: str) -> tuple[datetime, datetime]:
    start = datetime.fromisoformat(day).replace(tzinfo=UTC)
    return start, start + timedelta(days=1)
