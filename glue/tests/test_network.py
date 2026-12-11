"""The configuration snapshot must match the Java rule (Ids.java) and the database seed."""

import json

from scats_glue import network


def test_seeded_network_matches_the_shared_rule():
    detectors = network.seeded_detectors()
    assert len(detectors) == 720
    assert sum(d["is_strategic"] for d in detectors) == 480
    ids = {d["detector_id"] for d in detectors}
    assert "R02-S007-A3-D1" in ids
    assert "R01-S001-A1-D2" not in ids  # site 1, approach 1 has one detector
    assert "R01-S001-A2-D2" in ids


def test_snapshot_is_json_lines():
    lines = network.snapshot_json_lines().strip().split("\n")
    assert len(lines) == 720
    assert json.loads(lines[0]) == {
        "detector_id": "R01-S001-A1-D1",
        "site_id": "R01-S001",
        "region": "R01",
        "is_strategic": True,
    }
