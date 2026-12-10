output "database" {
  value = aws_glue_catalog_database.curated.name
}

output "job_name" {
  value = aws_glue_job.curate.name
}

output "registry_name" {
  value = aws_glue_registry.events.registry_name
}
