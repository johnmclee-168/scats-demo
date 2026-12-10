package dev.johnlee.scatsdemo.simulator.config;

import dev.johnlee.scatsdemo.events.TrafficEvent;
import dev.johnlee.scatsdemo.events.TrafficEventSerdes;
import dev.johnlee.scatsdemo.simulator.adapter.KafkaEventPublisher;
import dev.johnlee.scatsdemo.simulator.adapter.LocalDailyFileSink;
import dev.johnlee.scatsdemo.simulator.adapter.S3DailyFileSink;
import dev.johnlee.scatsdemo.simulator.app.DailyFileSink;
import dev.johnlee.scatsdemo.simulator.app.EventPublisher;
import dev.johnlee.scatsdemo.simulator.app.SimulatorEngine;
import dev.johnlee.scatsdemo.simulator.domain.Chaos;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** Wiring: idempotent Kafka producer (acks=all), daily-file sink, chaos state and the engine. */
@Configuration
@EnableScheduling
public class SimulatorConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  Chaos chaos() {
    return new Chaos();
  }

  @Bean(destroyMethod = "close")
  KafkaProducer<String, TrafficEvent> producer(
      @Value("${app.kafka.bootstrap-servers}") String bootstrap,
      @Value("${app.serde.mode:local}") String serdeMode,
      @Value("${app.aws.region:ap-southeast-2}") String region,
      @Value("${app.serde.registry:scats-demo}") String registry) {
    Map<String, Object> cfg =
        Map.of(
            ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,
            bootstrap,
            ProducerConfig.ACKS_CONFIG,
            "all",
            ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG,
            true,
            ProducerConfig.LINGER_MS_CONFIG,
            20,
            ProducerConfig.CLIENT_ID_CONFIG,
            "scats-demo-simulator");
    return new KafkaProducer<>(
        cfg,
        new StringSerializer(),
        TrafficEventSerdes.forMode(serdeMode, region, registry).serializer());
  }

  @Bean
  EventPublisher eventPublisher(KafkaProducer<String, TrafficEvent> producer) {
    return new KafkaEventPublisher(producer);
  }

  /** S3 landing/ in AWS when DAILY_FILE_BUCKET is set, otherwise a local directory. */
  @Bean
  DailyFileSink dailyFileSink(
      @Value("${app.daily-files.dir}") String dir,
      @Value("${app.daily-files.bucket:}") String bucket,
      @Value("${app.aws.region:ap-southeast-2}") String region) {
    if (!bucket.isBlank()) {
      return new S3DailyFileSink(S3Client.builder().region(Region.of(region)).build(), bucket);
    }
    return new LocalDailyFileSink(Path.of(dir));
  }

  @Bean
  SimulatorEngine engine(
      EventPublisher publisher,
      DailyFileSink files,
      Clock clock,
      Chaos chaos,
      @Value("${app.simulator.seed:42}") long seed) {
    return new SimulatorEngine(publisher, files, clock, chaos, seed);
  }
}
