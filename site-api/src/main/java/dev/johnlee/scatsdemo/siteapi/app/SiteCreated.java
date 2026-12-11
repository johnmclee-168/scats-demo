package dev.johnlee.scatsdemo.siteapi.app;

/** Published after a site is created; triggers LGA enrichment after the transaction commits. */
public record SiteCreated(String siteId) {}
