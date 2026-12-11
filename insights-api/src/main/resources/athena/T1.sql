-- T1 Most congested sites over a date range (Athena / Iceberg). Params: from, to, region, region. LIMIT is a validated integer.
SELECT site_id, region, sum(volume) AS volume, round(avg(congestion_index), 3) AS congestion_index
FROM ${db}.site_hourly
WHERE date BETWEEN date(?) AND date(?) AND (? = '' OR region = ?)
GROUP BY site_id, region
ORDER BY congestion_index DESC, site_id
LIMIT ${limit}
