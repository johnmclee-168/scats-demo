package dev.johnlee.scatsdemo.siteapi.config;

import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

/** Application wiring: UTC clock (injected everywhere), async + scheduling, ArcGIS HTTP client. */
@Configuration
@EnableAsync
@EnableScheduling
public class AppConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  /** Short timeouts: the ArcGIS lookup is best-effort and retried; it must never hang a thread. */
  @Bean("arcgisRestClient")
  RestClient arcgisRestClient(
      RestClient.Builder builder,
      @Value("${app.arcgis.connect-timeout:PT2S}") Duration connect,
      @Value("${app.arcgis.read-timeout:PT3S}") Duration read) {
    var settings =
        ClientHttpRequestFactorySettings.defaults()
            .withConnectTimeout(connect)
            .withReadTimeout(read);
    return builder.requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings)).build();
  }
}
