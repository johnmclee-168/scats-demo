package dev.johnlee.scatsdemo.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.amazonaws.services.schemaregistry.utils.AWSSchemaRegistryConstants;
import org.junit.jupiter.api.Test;

/**
 * Serde selection by SERDE_MODE and the Glue configuration (auto-registration off). The Glue serde
 * itself needs AWS credentials and a registry, so it is exercised in the cloud suite (E2E-11).
 */
class TrafficEventSerdesTest {

  @Test
  void localModeAndDefaults() {
    assertThat(TrafficEventSerdes.forMode("local", null, null))
        .isInstanceOf(TrafficEventSerde.class);
    assertThat(TrafficEventSerdes.forMode(null, null, null)).isInstanceOf(TrafficEventSerde.class);
    assertThatThrownBy(() -> TrafficEventSerdes.forMode("json", null, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void glueConfigDisablesAutoRegistration() {
    var cfg = GlueTrafficEventSerde.config("ap-southeast-2", "scats-demo");
    assertThat(cfg)
        .containsEntry(AWSSchemaRegistryConstants.AWS_REGION, "ap-southeast-2")
        .containsEntry(AWSSchemaRegistryConstants.REGISTRY_NAME, "scats-demo")
        .containsEntry(AWSSchemaRegistryConstants.SCHEMA_AUTO_REGISTRATION_SETTING, false)
        .containsEntry(AWSSchemaRegistryConstants.DATA_FORMAT, "AVRO");
    assertThat(GlueTrafficEventSerde.schemaName(EventType.DETECTOR_COUNT))
        .isEqualTo("scats-demo-DetectorCount");
  }
}
