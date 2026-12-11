package dev.johnlee.scatsdemo.insightsapi.app;

import dev.johnlee.scatsdemo.insightsapi.domain.QueryExecution;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import dev.johnlee.scatsdemo.insightsapi.domain.ValidatedQuery;
import java.util.Optional;

/** Port: Athena in AWS, PostgreSQL hot data locally. Engines only accept validated templates. */
public interface QueryEngine {

  String name();

  boolean supports(QueryTemplate template);

  /** Starts the query and returns its id immediately. */
  String start(ValidatedQuery query);

  /** Current state, or empty for an unknown id. */
  Optional<QueryExecution> get(String queryId);
}
