"""Unit tests for the lake's business rules (no Spark, no AWS)."""

import json
from datetime import UTC, date, datetime, timedelta

import pytest

from scats_glue import transform as t

T0 = datetime(2026, 12, 10, 9, 0, tzinfo=UTC)
KNOWN = {"R01-S001-A1-D1", "R01-S001-A2-D1"}


def raw(event_id="e1", detector="R01-S001-A1-D1", minute=T0, volume=10, occ=20.0, **extra):
    rec = {
        "eventType": "DetectorCount",
        "eventId": event_id,
        "siteId": "R01-S001",
        "regionId": "R01",
        "eventTime": (minute + timedelta(minutes=1)).isoformat().replace("+00:00", "Z"),
        "producedAt": minute.isoformat(),
        "detectorId": detector,
        "intervalStart": minute.isoformat().replace("+00:00", "Z"),
        "intervalSeconds": 60,
        "volume": volume,
        "occupancyPct": occ,
        "qualityFlag": None,
    }
    rec.update(extra)
    return json.dumps(rec)


def test_parse_raw_line_normalises_timestamps_and_rejects_garbage():
    rec = t.parse_raw_line(raw())
    assert rec["intervalStart"] == T0
    with pytest.raises(t.BadRecord, match="not JSON"):
        t.parse_raw_line("{nope")
    with pytest.raises(t.BadRecord, match="unknown eventType"):
        t.parse_raw_line('{"eventType": "Other"}')
    with pytest.raises(t.BadRecord, match="missing siteId"):
        t.parse_raw_line(raw(siteId=""))
    with pytest.raises(t.BadRecord, match="bad timestamp"):
        t.parse_raw_line(raw(eventTime="yesterday"))
    with pytest.raises(t.BadRecord, match="without time zone"):
        t.parse_raw_line(raw(eventTime="2026-12-10T09:00:00"))


def test_split_raw_quarantines_with_reasons_and_skips_other_types():
    hb = json.dumps(
        {"eventType": "Heartbeat", "eventId": "h", "siteId": "s", "regionId": "r", "eventTime": "2026-12-10T09:00:00Z"}
    )
    lines = [raw(), raw("e2", volume=-1), raw("e3", detector="NOPE", occ=150), "garbage", hb, "  "]
    valid, bad = t.split_raw(lines, KNOWN)
    assert [v["eventId"] for v in valid] == ["e1"]
    assert [b.reason for b in bad] == [
        "volume must be a non-negative integer",
        "unknown detector; occupancyPct must be between 0 and 100",
        "not JSON",
    ]
    assert t.validate_count(
        {"detectorId": "R01-S001-A1-D1", "intervalSeconds": 900, "volume": 1, "occupancyPct": 1}, KNOWN
    ) == ["intervalSeconds must be 60"]


def test_dedupe_keeps_first_per_event_id():
    assert [
        r["n"] for r in t.dedupe([{"eventId": "a", "n": 1}, {"eventId": "a", "n": 2}, {"eventId": "b", "n": 3}])
    ] == [1, 3]


def test_detector_intervals_aggregate_fifteen_minute_buckets():
    counts = [
        t.parse_raw_line(raw(f"e{i}", minute=T0 + timedelta(minutes=i), volume=i, occ=10.0 + i)) for i in range(16)
    ]
    rows = t.detector_intervals("R01-S001-A1-D1", counts)
    assert [(r["interval_start"], r["volume"], r["samples"]) for r in rows] == [
        (T0, sum(range(15)), 15),
        (T0 + timedelta(minutes=15), 15, 1),
    ]
    assert rows[0]["occupancy_pct"] == 17.0
    assert rows[0]["date"] == date(2026, 12, 10)
    assert {r["quality_flag"] for r in rows} == {"OK"}


def test_quality_flags_stuck_dead_and_recovery():
    stuck = [(T0 + timedelta(minutes=i), 12, 37.0) for i in range(10)]
    assert list(t.quality_flags(stuck).values())[-1] == "STUCK"
    assert list(t.quality_flags(stuck[:9]).values())[-1] == "OK"
    dead = [(T0 + timedelta(minutes=i), 0, 0.0) for i in range(10)]
    assert list(t.quality_flags(dead).values())[-1] == "DEAD"
    recovered = stuck + [(T0 + timedelta(minutes=10), 5, 12.0)]
    assert t.quality_flags(recovered)[T0 + timedelta(minutes=10)] == "OK"
    # a stuck minute marks its 15-minute bucket
    counts = [t.parse_raw_line(raw(f"s{i}", minute=T0 + timedelta(minutes=i), volume=12, occ=37.0)) for i in range(10)]
    assert t.detector_intervals("R01-S001-A1-D1", counts)[0]["quality_flag"] == "STUCK"


def test_degree_of_saturation_and_congestion_index():
    assert t.degree_of_saturation(30) == 0.6
    assert t.degree_of_saturation(30, 0.25) == 1.2
    assert t.degree_of_saturation(90, 0.0) == 1.5
    assert t.congestion_index(50, 1.5) == 0.7
    assert t.congestion_index(100, 1.5) == 1.0
    assert t.congestion_index(10, None) == 0.06


def test_site_hour_uses_strategic_detectors_for_ds():
    rows = [
        {"detector_id": "D1", "volume": 10, "occupancy_pct": 30.0},
        {"detector_id": "D2", "volume": 5, "occupancy_pct": 10.0},
    ]
    r = t.site_hour("S", "R01", T0, rows, {"D1"})
    assert (r["volume"], r["mean_ds"], r["date"]) == (15, 0.6, date(2026, 12, 10))
    assert r["congestion_index"] == t.congestion_index(20.0, 0.6)
    assert t.site_hour("S", "R01", T0, rows, set())["mean_ds"] is None


def test_parse_daily_csv_valid_and_quarantined_rows():
    text = "\n".join(
        [
            ",".join(t.DAILY_HEADER),
            "R01,R01-S001,R01-S001-A1-D1,2026-12-10T09:00:00Z,900,15,25.00",
            "R01,R01-S001,R01-S001-A1-D1,2026-12-10T09:15:00Z,900,-1,25.00",
            "R01,R01-S001,R01-S001-A1-D1,not-a-time,900,1,1",
            "R01,too,few",
            "",
        ]
    )
    rows, bad = t.parse_daily_csv(text, "f.csv")
    assert [(r["site_id"], r["volume"], r["date"]) for r in rows] == [("R01-S001", 15, date(2026, 12, 10))]
    assert [b.reason.split(":")[0] for b in bad] == ["out of range", "unparseable row", "unparseable row"]
    rows, bad = t.parse_daily_csv("wrong,header\n1,2", "g.csv")
    assert rows == [] and bad[0].reason == "unexpected header"
    assert t.parse_daily_csv("", "h.csv")[1][0].reason == "unexpected header"


def test_reconcile_statuses():
    d = date(2026, 12, 10)
    stream = {("A", "R01", d): 100, ("B", "R01", d): 50, ("C", "R01", d): 7, ("Z", "R01", d): 0}
    files = {("A", "R01", d): 100, ("B", "R01", d): 60, ("D", "R01", d): 9, ("Z", "R01", d): 0}
    by_site = {r["site_id"]: r for r in t.reconcile(stream, files)}
    assert by_site["A"]["status"] == "MATCH"
    assert (by_site["B"]["status"], by_site["B"]["difference"]) == ("MISMATCH", -10)
    assert by_site["C"]["status"] == "MISSING_FILE"
    assert by_site["D"]["status"] == "MISSING_STREAM"
    assert by_site["Z"]["status"] == "MATCH"
    assert t.reconcile({("Y", "R", d): 1}, {("Y", "R", d): 0})[0]["status"] == "MISMATCH"


def test_time_helpers():
    assert t.hour_start(T0 + timedelta(minutes=59)) == T0
    assert t.fifteen_minute_start(T0 + timedelta(minutes=29)) == T0 + timedelta(minutes=15)
    assert t.day_bounds("2026-12-10") == (datetime(2026, 12, 10, tzinfo=UTC), datetime(2026, 12, 11, tzinfo=UTC))
