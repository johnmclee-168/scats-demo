-- T1 (local engine) over hot 15-minute rows. Congestion index = min(1, 0.6 * occupancy + 0.4 * DS / 1.5), same as the Glue job.
SELECT s.site_id, s.region_id AS region, sum(c.volume) AS volume,
       round(avg(least(1.0, 0.6 * c.occupancy_pct / 100 + 0.4 * coalesce(c.ds, 0) / 1.5)), 3) AS congestion_index
FROM detector_count c
JOIN detector d USING (detector_id) JOIN approach a USING (approach_id) JOIN site s USING (site_id)
WHERE c.interval_seconds = 900 AND c.interval_start >= :from AND c.interval_start < :toExclusive
  AND (:region = '' OR s.region_id = :region)
GROUP BY s.site_id, s.region_id
ORDER BY congestion_index DESC, s.site_id
LIMIT :limit
