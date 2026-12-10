package dev.johnlee.scatsdemo.statusprocessor.config;

import dev.johnlee.scatsdemo.events.TrafficEventSerdes;
import dev.johnlee.scatsdemo.statusprocessor.adapter.DlqDeserializationHandler;
import dev.johnlee.scatsdemo.statusprocessor.app.StatusSink;
import dev.johnlee.scatsdemo.statusprocessor.app.TopologyFactory;
import dev.johnlee.scatsdemo.statusprocessor.app.TrafficProcessor;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.kafka.KafkaStreamsMetrics;
import java.time.Duration;
import java.util.Properties;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StreamsConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Kafka Streams wiring: exactly-once processing inside Kafka (state stores and offsets commit
 * together), DLQ for unparseable records, metrics (including consumer lag) and a health indicator
 * that is part of the readiness group.
 */
@Configuration
@EnableScheduling
public class StreamsConfiguration {

  @Bean(destroyMethod = "")
  KafkaStreams kafkaStreams(
      StatusSink sink,
      MeterRegistry registry,
      @Value("${app.kafka.bootstrap-servers}") String bootstrap,
      @Value("${app.kafka.application-id:scats-demo-status-processor}") String applicationId,
      @Value("${app.kafka.replication-factor:1}") int replication,
      @Value("${app.link.threshold:PT30S}") Duration threshold,
      @Value("${app.link.check-interval:PT5S}") Duration checkInterval,
      @Value("${app.kafka.state-dir:/tmp/kafka-streams}") String stateDir,
      @Value("${app.serde.mode:local}") String serdeMode,
      @Value("${app.aws.region:ap-southeast-2}") String region,
      @Value("${app.serde.registry:scats-demo}") String schemaRegistry) {
    Properties p = new Properties();
    p.put(StreamsConfig.APPLICATION_ID_CONFIG, applicationId);
    p.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
    p.put(StreamsConfig.PROCESSING_GUARANTEE_CONFIG, StreamsConfig.EXACTLY_ONCE_V2);
    p.put(StreamsConfig.REPLICATION_FACTOR_CONFIG, replication);
    p.put(StreamsConfig.STATE_DIR_CONFIG, stateDir);
    p.put(
        StreamsConfig.DEFAULT_DESERIALIZATION_EXCEPTION_HANDLER_CLASS_CONFIG,
        DlqDeserializationHandler.class);
    p.put(StreamsConfig.COMMIT_INTERVAL_MS_CONFIG, 1000);
    KafkaStreams streams =
        new KafkaStreams(
            TopologyFactory.build(
                sink,
                threshold,
                checkInterval,
                TrafficEventSerdes.forMode(serdeMode, region, schemaRegistry)),
            p);
    new KafkaStreamsMetrics(streams).bindTo(registry);
    io.micrometer.core.instrument.Gauge.builder(
            "scats.status.heartbeat.age.max",
            TrafficProcessor.MAX_HEARTBEAT_AGE_MS,
            v -> v.get() / 1000.0)
        .baseUnit("seconds")
        .description("Oldest heartbeat among sites whose link is up")
        .register(registry);
    return streams;
  }

  @Bean
  SmartLifecycle streamsLifecycle(KafkaStreams streams) {
    return new SmartLifecycle() {
      private volatile boolean running;

      @Override
      public void start() {
        streams.start();
        running = true;
      }

      @Override
      public void stop() {
        streams.close(Duration.ofSeconds(10));
        running = false;
      }

      @Override
      public boolean isRunning() {
        return running;
      }
    };
  }

  @Bean
  HealthIndicator kafkaStreamsHealthIndicator(KafkaStreams streams) {
    return () -> {
      KafkaStreams.State state = streams.state();
      boolean up = state == KafkaStreams.State.RUNNING || state == KafkaStreams.State.REBALANCING;
      return (up ? Health.up() : Health.down()).withDetail("state", state.name()).build();
    };
  }
}
