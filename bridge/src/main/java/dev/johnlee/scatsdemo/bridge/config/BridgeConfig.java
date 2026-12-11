package dev.johnlee.scatsdemo.bridge.config;

import dev.johnlee.scatsdemo.bridge.adapter.AwsKinesisPort;
import dev.johnlee.scatsdemo.bridge.app.BridgeLoop;
import dev.johnlee.scatsdemo.bridge.app.Forwarder;
import dev.johnlee.scatsdemo.bridge.app.KinesisPort;
import dev.johnlee.scatsdemo.events.EventType;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import dev.johnlee.scatsdemo.events.TrafficEventSerdes;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.kafka.KafkaClientMetrics;
import java.time.Duration;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.kinesis.KinesisClient;

/**
 * Wiring for the bridge: a Kafka consumer (group "bridge", manual commits, read_committed), the
 * Kinesis client for ap-southeast-2, the forwarder with retries, and a lifecycle-managed loop.
 */
@Configuration
public class BridgeConfig {

  @Bean(destroyMethod = "close")
  KinesisClient kinesisClient(@Value("${app.aws.region:ap-southeast-2}") String region) {
    return KinesisClient.builder().region(Region.of(region)).build();
  }

  @Bean
  KinesisPort kinesisPort(
      KinesisClient client, @Value("${app.kinesis.stream-arn}") String streamArn) {
    return new AwsKinesisPort(client, streamArn);
  }

  @Bean
  Forwarder forwarder(KinesisPort kinesis) {
    return new Forwarder(kinesis, d -> Thread.sleep(d.toMillis()), 6, Duration.ofMillis(200));
  }

  @Bean
  KafkaConsumer<String, TrafficEvent> bridgeConsumer(
      @Value("${app.kafka.bootstrap-servers}") String bootstrap,
      MeterRegistry meters,
      @Value("${app.serde.mode:local}") String serdeMode,
      @Value("${app.aws.region:ap-southeast-2}") String region,
      @Value("${app.serde.registry:scats-demo}") String registry) {
    Map<String, Object> cfg =
        Map.of(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap,
            ConsumerConfig.GROUP_ID_CONFIG, "bridge",
            ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
            ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed",
            ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 2000,
            ConsumerConfig.CLIENT_ID_CONFIG, "scats-demo-bridge");
    KafkaConsumer<String, TrafficEvent> consumer =
        new KafkaConsumer<>(
            cfg,
            new StringDeserializer(),
            TrafficEventSerdes.forMode(serdeMode, region, registry).deserializer());
    new KafkaClientMetrics(consumer).bindTo(meters);
    return consumer;
  }

  @Bean
  BridgeLoop bridgeLoop(
      KafkaConsumer<String, TrafficEvent> consumer, Forwarder forwarder, MeterRegistry registry) {
    BridgeLoop loop =
        new BridgeLoop(consumer, forwarder, EventType.topics(), Duration.ofSeconds(1));
    Gauge.builder("scats.bridge.forwarded", loop, BridgeLoop::forwarded).register(registry);
    return loop;
  }

  @Bean
  SmartLifecycle bridgeLifecycle(BridgeLoop loop) {
    return new SmartLifecycle() {
      private Thread thread;

      @Override
      public void start() {
        thread = Thread.ofPlatform().name("bridge-loop").start(loop);
      }

      @Override
      public void stop() {
        loop.stop();
      }

      @Override
      public boolean isRunning() {
        return thread != null && thread.isAlive();
      }
    };
  }
}
