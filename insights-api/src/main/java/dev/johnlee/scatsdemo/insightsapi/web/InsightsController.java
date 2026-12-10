package dev.johnlee.scatsdemo.insightsapi.web;

import dev.johnlee.scatsdemo.insightsapi.app.InsightsService;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryExecution;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Async insight queries over fixed templates: POST starts a query (202 + Location), GET polls it
 * until SUCCEEDED or FAILED. Clients never send SQL.
 */
@RestController
@RequestMapping("/v1/insights")
public class InsightsController {

  private final InsightsService insights;

  public InsightsController(InsightsService insights) {
    this.insights = insights;
  }

  /** Request body: the template id and its parameters as strings. */
  public record StartQuery(String template, Map<String, String> params) {}

  public record TemplateInfo(String id, String description, List<QueryTemplate.Param> params) {}

  @GetMapping("/templates")
  public Map<String, Object> templates() {
    return Map.of(
        "engine", insights.engineName(),
        "templates",
            Arrays.stream(QueryTemplate.values())
                .map(t -> new TemplateInfo(t.name(), t.description(), t.params()))
                .toList());
  }

  @PostMapping("/queries")
  public ResponseEntity<QueryExecution> start(@RequestBody StartQuery body) {
    QueryExecution started = insights.start(body.template(), body.params());
    return ResponseEntity.accepted()
        .location(URI.create("/v1/insights/queries/" + started.queryId()))
        .body(started);
  }

  @GetMapping("/queries/{queryId}")
  public QueryExecution get(@PathVariable String queryId) {
    return insights.get(queryId);
  }
}
