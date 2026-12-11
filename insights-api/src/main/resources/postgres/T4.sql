-- T4 (local engine): DS distribution of 15-minute strategic-detector intervals at peak hours (Sydney time).
SELECT width_bucket(c.ds, 0, 1.5, 6) AS ds_bucket, count(*) AS count
FROM detector_count c
JOIN detector d USING (detector_id) JOIN approach a USING (approach_id) JOIN site s USING (site_id)
WHERE c.interval_seconds = 900 AND c.ds IS NOT NULL AND s.region_id = :region
  AND c.interval_start >= :from AND c.interval_start < :toExclusive
  AND extract(hour FROM c.interval_start AT TIME ZONE 'Australia/Sydney') IN (7, 8, 9, 16, 17, 18)
GROUP BY 1
ORDER BY 1
