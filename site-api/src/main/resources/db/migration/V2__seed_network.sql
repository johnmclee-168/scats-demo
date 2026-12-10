-- Seeded synthetic network (docs/data-model.md, events/.../Ids.java): 3 regions x 40 sites, laid out
-- on an 8 x 5 grid around three Sydney centres; 4 approaches per site; approach a of site s has
-- 1 + ((s + a) % 2) detectors; D1 of each approach is strategic. LGA is left NULL so the ArcGIS
-- enrichment fills it in. All data is synthetic.

INSERT INTO region (region_id, name) VALUES
    ('R01', 'Parramatta (synthetic)'),
    ('R02', 'Sydney CBD (synthetic)'),
    ('R03', 'Liverpool (synthetic)');

WITH centre(region_id, region_no, lon, lat) AS (
    VALUES ('R01', 1, 151.003, -33.815), ('R02', 2, 151.200, -33.880), ('R03', 3, 150.905, -33.930)
), s AS (
    SELECT c.region_id, n AS site_no,
           c.lon + ((n - 1) % 8 - 3.5) * 0.006 AS lon,
           c.lat + ((n - 1) / 8 - 2.0) * 0.006 AS lat
    FROM centre c CROSS JOIN generate_series(1, 40) AS n
)
INSERT INTO site (site_id, region_id, name, geom)
SELECT region_id || '-S' || lpad(site_no::text, 3, '0'),
       region_id,
       'Intersection ' || site_no || ' (' || region_id || ')',
       ST_SetSRID(ST_MakePoint(lon, lat), 4326)
FROM s;

INSERT INTO approach (approach_id, site_id, direction)
SELECT site_id || '-A' || a, site_id, (ARRAY['N', 'E', 'S', 'W'])[a]
FROM site CROSS JOIN generate_series(1, 4) AS a
WHERE site_id ~ '^R0[1-3]-S[0-9]{3}$';

INSERT INTO detector (detector_id, approach_id, is_strategic)
SELECT a.approach_id || '-D' || d, a.approach_id, d = 1
FROM approach a
CROSS JOIN LATERAL (
    SELECT substring(a.approach_id from '-S([0-9]{3})-')::int AS site_no,
           substring(a.approach_id from '-A([0-9])$')::int AS approach_no
) n
CROSS JOIN LATERAL generate_series(1, 1 + ((n.site_no + n.approach_no) % 2)) AS d;

INSERT INTO site_status (site_id, mode, mode_since, last_event_time)
SELECT site_id, 'MASTERLINK', now(), 'epoch'::timestamptz FROM site;
