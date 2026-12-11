package dev.johnlee.scatsdemo.insightsapi.app;

import dev.johnlee.scatsdemo.insightsapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryExecution;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryNotFoundException;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import dev.johnlee.scatsdemo.insightsapi.domain.UnsupportedTemplateException;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Async insight queries: validate the template and parameters, start, then poll by id. */
@Service
public class InsightsService {

  private final QueryEngine engine;

  public InsightsService(QueryEngine engine) {
    this.engine = engine;
  }

  public QueryExecution start(String templateId, Map<String, String> params) {
    QueryTemplate template = QueryTemplate.parse(templateId);
    var query = template.validate(params);
    if (!engine.supports(template)) {
      throw new UnsupportedTemplateException(template, engine.name());
    }
    return QueryExecution.pending(engine.start(query), QueryExecution.QUEUED);
  }

  public QueryExecution get(String queryId) {
    if (queryId == null || !queryId.matches("[A-Za-z0-9-]{8,64}")) {
      throw new InvalidRequestException("queryId", "is not a valid query id");
    }
    return engine.get(queryId).orElseThrow(() -> new QueryNotFoundException(queryId));
  }

  public String engineName() {
    return engine.name();
  }
}
