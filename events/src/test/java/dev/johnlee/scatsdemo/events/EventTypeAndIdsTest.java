package dev.johnlee.scatsdemo.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Topic naming, schema availability and the deterministic seeded-network rule. */
class EventTypeAndIdsTest {

  @Test
  void fromTopic_knownAndUnknownTopics() {
    assertThat(EventType.fromTopic("scats-demo.heartbeat.v1")).isEqualTo(EventType.HEARTBEAT);
    assertThatThrownBy(() -> EventType.fromTopic("nope"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(EventType.topics()).hasSize(4).allMatch(t -> t.startsWith("scats-demo."));
  }

  @Test
  void schemaCatalog_everyVersionUpToLatestExists() {
    for (EventType t : EventType.values()) {
      for (int v = 1; v <= t.latestVersion(); v++) {
        assertThat(SchemaCatalog.schema(t, v).getName()).isEqualTo(t.schemaName());
      }
      assertThat(t.schemaName()).isNotBlank();
    }
    assertThatThrownBy(() -> SchemaCatalog.schema(EventType.HEARTBEAT, 99))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void seededDetectors_followTheDocumentedRule() {
    var detectors = Ids.seededDetectors();
    // 40 sites per region: half the approaches have 1 detector, half have 2 -> 6 per site on
    // average
    assertThat(detectors).hasSize(3 * 40 * 6);
    assertThat(Ids.site(2, 7)).isEqualTo("R02-S007");
    assertThat(Ids.detector(Ids.approach("R02-S007", 3), 1)).isEqualTo("R02-S007-A3-D1");
    assertThat(detectors).filteredOn(Ids.SeededDetector::strategic).hasSize(3 * 40 * 4);
    assertThat(Ids.detectorsOnApproach(1, 1)).isEqualTo(1);
    assertThat(Ids.detectorsOnApproach(1, 2)).isEqualTo(2);
  }
}
