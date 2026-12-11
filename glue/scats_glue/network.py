"""The seeded synthetic network, mirroring events/.../Ids.java and site-api's V2 seed migration.

3 regions x 40 sites x 4 approaches; approach a of site s has 1 + ((s + a) % 2) detectors (6 per site,
720 in total); detector D1 of each approach is strategic. Used to build the configuration snapshot
(config/detectors.json) that the Glue job validates detector ids against.
"""

from __future__ import annotations

import json

REGIONS, SITES_PER_REGION, APPROACHES = 3, 40, 4


def seeded_detectors() -> list[dict]:
    out = []
    for r in range(1, REGIONS + 1):
        region = f"R{r:02d}"
        for s in range(1, SITES_PER_REGION + 1):
            site = f"{region}-S{s:03d}"
            for a in range(1, APPROACHES + 1):
                for d in range(1, 1 + 1 + ((s + a) % 2)):
                    out.append(
                        {"detector_id": f"{site}-A{a}-D{d}", "site_id": site, "region": region, "is_strategic": d == 1}
                    )
    return out


def snapshot_json_lines() -> str:
    """Newline-delimited JSON, the format spark.read.json expects."""
    return "\n".join(json.dumps(d) for d in seeded_detectors()) + "\n"
