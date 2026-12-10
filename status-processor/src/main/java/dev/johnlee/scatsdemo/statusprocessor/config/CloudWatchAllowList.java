package dev.johnlee.scatsdemo.statusprocessor.config;

import io.micrometer.cloudwatch2.CloudWatchMeterRegistry;
import io.micrometer.core.instrument.config.MeterFilter;
import java.util.List;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Only a short allow-list of metrics goes to CloudWatch (custom metrics cost money, CLAUDE.md cost
 * rule); Prometheus still exposes everything. Export is off unless CLOUDWATCH_METRICS_ENABLED=true.
 */
@Configuration
public class CloudWatchAllowList {

  static final List<String> ALLOWED =
      List.of(
          "scats.status.heartbeat.age.max",
          "scats.status.link.lost",
          "scats.bridge.forwarded",
          "kafka.consumer.fetch.manager.records.lag.max");

  @Bean
  MeterRegistryCustomizer<CloudWatchMeterRegistry> cloudWatchMeterFilter() {
    return registry ->
        registry.config().meterFilter(MeterFilter.denyUnless(id -> ALLOWED.contains(id.getName())));
  }
}
