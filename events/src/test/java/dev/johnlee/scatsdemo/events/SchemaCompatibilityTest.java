package dev.johnlee.scatsdemo.events;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.avro.SchemaCompatibility;
import org.apache.avro.SchemaCompatibility.SchemaCompatibilityType;
import org.junit.jupiter.api.Test;

/**
 * Contract check run in every event producer's and consumer's CI (via the shared events module):
 * each schema version must be BACKWARD compatible with the previous one - a consumer on the new
 * schema can read data written with the old one (the rule the Glue Schema Registry enforces too).
 */
class SchemaCompatibilityTest {

  @Test
  void everyVersionCanReadThePreviousVersion() {
    for (EventType type : EventType.values()) {
      for (int v = 2; v <= type.latestVersion(); v++) {
        var result =
            SchemaCompatibility.checkReaderWriterCompatibility(
                SchemaCatalog.schema(type, v), SchemaCatalog.schema(type, v - 1));
        assertThat(result.getType())
            .as("%s v%d must read v%d: %s", type, v, v - 1, result.getDescription())
            .isEqualTo(SchemaCompatibilityType.COMPATIBLE);
      }
    }
  }

  @Test
  void latestSchemasHaveTheCommonEnvelope() {
    for (EventType type : EventType.values()) {
      var schema = SchemaCatalog.latest(type);
      for (String field :
          new String[] {
            "eventId", "siteId", "regionId", "eventTime", "producedAt", "schemaVersion"
          }) {
        assertThat(schema.getField(field)).as("%s.%s", type, field).isNotNull();
      }
    }
  }
}
