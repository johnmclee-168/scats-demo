package dev.johnlee.scatsdemo.insightsapi.config;

import dev.johnlee.scatsdemo.insightsapi.adapter.AthenaQueryEngine;
import dev.johnlee.scatsdemo.insightsapi.adapter.PostgresQueryEngine;
import dev.johnlee.scatsdemo.insightsapi.app.QueryEngine;
import java.time.Clock;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.athena.AthenaClient;

/** QUERY_ENGINE=postgres (local, default) or athena (AWS). */
@Configuration
public class EngineConfig {

  @Bean
  @ConditionalOnProperty(name = "app.query-engine", havingValue = "postgres", matchIfMissing = true)
  QueryEngine postgresEngine(JdbcClient jdbc) {
    return new PostgresQueryEngine(
        jdbc, Executors.newVirtualThreadPerTaskExecutor(), Clock.systemUTC());
  }

  @Bean
  @ConditionalOnProperty(name = "app.query-engine", havingValue = "athena")
  QueryEngine athenaEngine(
      @Value("${app.aws.region:ap-southeast-2}") String region,
      @Value("${app.athena.workgroup}") String workgroup,
      @Value("${app.athena.database}") String database) {
    return new AthenaQueryEngine(
        AthenaClient.builder().region(Region.of(region)).build(), workgroup, database);
  }
}
