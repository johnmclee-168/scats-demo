-- T2 Faulty detectors in the last N days (Athena / Iceberg). Params: region, region. DAYS is a validated integer.
SELECT detector_id, site_id, region, quality_flag, count(*) AS intervals,
       min(interval_start) AS first_seen, max(interval_start) AS last_seen
FROM ${db}.detector_interval
WHERE quality_flag IN ('STUCK', 'DEAD') AND date >= date_add('day', -${days}, current_date) AND (? = '' OR region = ?)
GROUP BY detector_id, site_id, region, quality_flag
ORDER BY intervals DESC, detector_id
LIMIT 200
