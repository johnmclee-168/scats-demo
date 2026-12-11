-- T4 DS distribution at peak hours (07-10 and 16-19 Sydney time) (Athena / Iceberg). Params: from, to, region.
SELECT width_bucket(mean_ds, 0, 1.5, 6) AS ds_bucket, count(*) AS count
FROM ${db}.site_hourly
WHERE date BETWEEN date(?) AND date(?) AND region = ?
  AND mean_ds IS NOT NULL
  AND hour(at_timezone(hour_start, 'Australia/Sydney')) IN (7, 8, 9, 16, 17, 18)
GROUP BY 1
ORDER BY 1
