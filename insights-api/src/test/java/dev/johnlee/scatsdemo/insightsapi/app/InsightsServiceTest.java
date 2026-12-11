package dev.johnlee.scatsdemo.insightsapi.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.johnlee.scatsdemo.insightsapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryExecution;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryNotFoundException;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import dev.johnlee.scatsdemo.insightsapi.domain.UnsupportedTemplateException;
import dev.johnlee.scatsdemo.insightsapi.domain.ValidatedQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The service validates before the engine sees anything and maps unknown ids to not found. */
class InsightsServiceTest {

  static class FakeEngine implements QueryEngine {
    final List<ValidatedQuery> started = new ArrayList<>();

    @Override
    public String name() {
      return "fake";
    }

    @Override
    public boolean supports(QueryTemplate t) {
      return t != QueryTemplate.T3;
    }

    @Override
    public String start(ValidatedQuery q) {
      started.add(q);
      return "query-0001";
    }

    @Override
    public Optional<QueryExecution> get(String id) {
      return id.equals("query-0001")
          ? Optional.of(QueryExecution.pending(id, QueryExecution.RUNNING))
          : Optional.empty();
    }
  }

  final FakeEngine engine = new FakeEngine();
  final InsightsService service = new InsightsService(engine);

  @Test
  void start_validatesThenStarts() {
    var e = service.start("T2", Map.of("days", "3"));
    assertThat(e.queryId()).isEqualTo("query-0001");
    assertThat(e.status()).isEqualTo(QueryExecution.QUEUED);
    assertThat(engine.started.getFirst().params()).containsEntry("days", 3);
    assertThatThrownBy(() -> service.start("T2", Map.of("days", "0")))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> service.start("T3", Map.of("date", "2026-12-10")))
        .isInstanceOf(UnsupportedTemplateException.class);
    assertThat(engine.started).hasSize(1);
    assertThat(service.engineName()).isEqualTo("fake");
  }

  @Test
  void get_validIdUnknownIdAndBadId() {
    assertThat(service.get("query-0001").status()).isEqualTo(QueryExecution.RUNNING);
    assertThatThrownBy(() -> service.get("query-9999")).isInstanceOf(QueryNotFoundException.class);
    assertThatThrownBy(() -> service.get("../etc")).isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> service.get(null)).isInstanceOf(InvalidRequestException.class);
  }
}
