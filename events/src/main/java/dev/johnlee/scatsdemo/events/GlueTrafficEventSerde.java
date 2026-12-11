package dev.johnlee.scatsdemo.events;

import com.amazonaws.services.schemaregistry.deserializers.GlueSchemaRegistryKafkaDeserializer;
import com.amazonaws.services.schemaregistry.serializers.GlueSchemaRegistryKafkaSerializer;
import com.amazonaws.services.schemaregistry.utils.AWSSchemaRegistryConstants;
import com.amazonaws.services.schemaregistry.utils.AvroRecordType;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import org.apache.avro.generic.GenericRecord;
import org.apache.kafka.common.serialization.Deserializer;
import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.common.serialization.Serializer;

/**
 * Kafka serde for {@code SERDE_MODE=glue}: Avro with the AWS Glue Schema Registry. Schemas are
 * registered by Terraform with BACKWARD compatibility (auto-registration is off, so a producer can
 * never publish an unreviewed schema). The registry's schema names are {@link #schemaName}.
 */
public final class GlueTrafficEventSerde implements Serde<TrafficEvent> {

  private final Map<EventType, GlueSchemaRegistryKafkaSerializer> serializers =
      new EnumMap<>(EventType.class);
  private final GlueSchemaRegistryKafkaDeserializer deserializer;

  public GlueTrafficEventSerde(String region, String registryName) {
    for (EventType type : EventType.values()) {
      GlueSchemaRegistryKafkaSerializer s = new GlueSchemaRegistryKafkaSerializer();
      Map<String, Object> cfg = config(region, registryName);
      cfg.put(AWSSchemaRegistryConstants.SCHEMA_NAME, schemaName(type));
      s.configure(cfg, false);
      serializers.put(type, s);
    }
    deserializer = new GlueSchemaRegistryKafkaDeserializer();
    deserializer.configure(config(region, registryName), false);
  }

  /** Registry schema name for an event type, for example {@code scats-demo-DetectorCount}. */
  public static String schemaName(EventType type) {
    return "scats-demo-" + type.schemaName();
  }

  static Map<String, Object> config(String region, String registryName) {
    Map<String, Object> cfg = new HashMap<>();
    cfg.put(AWSSchemaRegistryConstants.AWS_REGION, region);
    cfg.put(AWSSchemaRegistryConstants.REGISTRY_NAME, registryName);
    cfg.put(AWSSchemaRegistryConstants.DATA_FORMAT, "AVRO");
    cfg.put(AWSSchemaRegistryConstants.AVRO_RECORD_TYPE, AvroRecordType.GENERIC_RECORD.getName());
    cfg.put(AWSSchemaRegistryConstants.SCHEMA_AUTO_REGISTRATION_SETTING, false);
    return cfg;
  }

  @Override
  public Serializer<TrafficEvent> serializer() {
    return (topic, event) -> {
      if (event == null) {
        return null;
      }
      EventType type = event.type();
      GenericRecord record =
          LocalAvroCodec.AvroMapping.toRecord(
              event, SchemaCatalog.latest(type), type.latestVersion());
      return serializers.get(type).serialize(topic, record);
    };
  }

  @Override
  public Deserializer<TrafficEvent> deserializer() {
    return (topic, bytes) -> {
      if (bytes == null) {
        return null;
      }
      Object value = deserializer.deserialize(topic, bytes);
      if (!(value instanceof GenericRecord record)) {
        throw new InvalidEventException("Glue deserialiser returned " + value);
      }
      return LocalAvroCodec.AvroMapping.fromRecord(EventType.fromTopic(topic), record);
    };
  }
}
