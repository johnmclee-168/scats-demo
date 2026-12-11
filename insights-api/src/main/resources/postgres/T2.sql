-- T2 (local engine): faulty 1-minute readings in the hot window (at most 48 h kept).
SELECT c.detector_id, s.site_id, s.region_id AS region, c.quality_flag, count(*) AS intervals,
       min(c.interval_start) AS first_seen, max(c.interval_start) AS last_seen
FROM detector_count c
JOIN detector d USING (detector_id) JOIN approach a USING (approach_id) JOIN site s USING (site_id)
WHERE c.interval_seconds = 60 AND c.quality_flag IN ('STUCK', 'DEAD')
  AND c.interval_start >= now() - make_interval(days => :days)
  AND (:region = '' OR s.region_id = :region)
GROUP BY c.detector_id, s.site_id, s.region_id, c.quality_flag
ORDER BY intervals DESC, c.detector_id
LIMIT 200
