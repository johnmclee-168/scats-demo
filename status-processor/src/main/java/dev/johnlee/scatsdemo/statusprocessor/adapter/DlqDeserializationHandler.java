package dev.johnlee.scatsdemo.statusprocessor.adapter;

import dev.johnlee.scatsdemo.events.EventType;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.streams.errors.DeserializationExceptionHandler;
import org.apache.kafka.streams.errors.ErrorHandlerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Unparseable records are copied, unchanged, to the dead-letter topic with the reason and origin in
 * headers, and processing continues (a poison message never stops the stream).
 */
public class DlqDeserializationHandler implements DeserializationExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(DlqDeserializationHandler.class);
  private KafkaProducer<byte[], byte[]> producer;

  @Override
  public DeserializationHandlerResponse handle(
      ErrorHandlerContext context, ConsumerRecord<byte[], byte[]> record, Exception exception) {
    log.warn(
        "sending unparseable record {}-{}@{} to DLQ: {}",
        record.topic(),
        record.partition(),
        record.offset(),
        exception.getMessage());
    var out = new ProducerRecord<>(EventType.DLQ_TOPIC, record.key(), record.value());
    out.headers().add("x-source-topic", record.topic().getBytes(StandardCharsets.UTF_8));
    out.headers()
        .add("x-source-offset", Long.toString(record.offset()).getBytes(StandardCharsets.UTF_8));
    out.headers()
        .add("x-error", String.valueOf(exception.getMessage()).getBytes(StandardCharsets.UTF_8));
    producer.send(out);
    return DeserializationHandlerResponse.CONTINUE;
  }

  @Override
  public void configure(Map<String, ?> configs) {
    producer =
        new KafkaProducer<>(
            Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
                configs.get("bootstrap.servers"),
                ProducerConfig.CLIENT_ID_CONFIG,
                "scats-demo-status-processor-dlq"),
            new ByteArraySerializer(),
            new ByteArraySerializer());
  }
}
