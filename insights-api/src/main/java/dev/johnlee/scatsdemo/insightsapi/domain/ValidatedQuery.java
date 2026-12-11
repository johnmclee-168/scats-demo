package dev.johnlee.scatsdemo.insightsapi.domain;

import java.util.Map;

/** A template with validated, typed parameter values (the only input query engines accept). */
public record ValidatedQuery(QueryTemplate template, Map<String, Object> params) {}
