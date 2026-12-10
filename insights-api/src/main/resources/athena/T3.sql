-- T3 Stream vs daily-file reconciliation for a day (Athena / Iceberg). Params: date, region, region.
SELECT site_id, region, stream_volume, file_volume, difference, status
FROM ${db}.reconciliation
WHERE date = date(?) AND (? = '' OR region = ?)
ORDER BY abs(difference) DESC, site_id
LIMIT 500
