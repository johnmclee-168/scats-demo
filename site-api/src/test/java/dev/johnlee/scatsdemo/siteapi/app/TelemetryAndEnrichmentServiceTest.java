package dev.johnlee.scatsdemo.siteapi.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.johnlee.scatsdemo.siteapi.domain.GeoPoint;
import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import dev.johnlee.scatsdemo.siteapi.domain.TimeRange;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Telemetry defaults and validation; LGA enrichment never blocks and retries after failures. */
class TelemetryAndEnrichmentServiceTest {

  static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
  final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
  final TelemetryRepository telemetry = mock(TelemetryRepository.class);
  final TelemetryService telemetryService = new TelemetryService(telemetry, clock);
  final SiteRepository sites = mock(SiteRepository.class);
  final LgaLookup lookup = mock(LgaLookup.class);
  final LgaEnrichmentService enrichment =
      new LgaEnrichmentService(sites, lookup, clock, Duration.ofSeconds(10));

  @Test
  void counts_defaultsToLastTwoHours() {
    when(telemetry.detectorExists("D")).thenReturn(true);
    when(telemetry.counts(eq("D"), any(), eq(60))).thenReturn(List.of());
    telemetryService.counts("D", null, null, null);
    var range = ArgumentCaptor.forClass(TimeRange.class);
    verify(telemetry).counts(eq("D"), range.capture(), eq(60));
    assertThat(range.getValue().to()).isEqualTo(NOW);
    assertThat(range.getValue().from()).isEqualTo(NOW.minus(Duration.ofHours(2)));
  }

  @Test
  void counts_unknownDetectorAndBadInterval() {
    when(telemetry.detectorExists("X")).thenReturn(false);
    assertThatThrownBy(() -> telemetryService.counts("X", null, null, 900))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> telemetryService.counts("X", null, null, 5))
        .isInstanceOf(InvalidRequestException.class);
  }

  @Test
  void alerts_stateAndLimitValidation() {
    when(telemetry.alerts(anyBoolean(), any(), any(), anyInt())).thenReturn(List.of());
    telemetryService.alerts(null, " ", null, null);
    verify(telemetry).alerts(true, null, null, 200);
    telemetryService.alerts("ALL", "S", "R", 5);
    verify(telemetry).alerts(false, "S", "R", 5);
    assertThatThrownBy(() -> telemetryService.alerts("closed", null, null, null))
        .hasMessageContaining("state");
    assertThatThrownBy(() -> telemetryService.alerts(null, null, null, 0))
        .hasMessageContaining("limit");
  }

  private static boolean anyBoolean() {
    return org.mockito.ArgumentMatchers.anyBoolean();
  }

  @Test
  void enrich_setsLgaWhenLookupSucceeds() {
    when(sites.location("S")).thenReturn(Optional.of(new GeoPoint(-33.8, 151.0)));
    when(lookup.lgaAt(any())).thenReturn("City of Parramatta");
    assertThat(enrichment.enrich("S")).isTrue();
    verify(sites).setLga("S", "City of Parramatta", NOW);
  }

  @Test
  void enrich_marksCheckedWhenServiceIsDown() {
    when(sites.location("S")).thenReturn(Optional.of(new GeoPoint(-33.8, 151.0)));
    when(lookup.lgaAt(any())).thenThrow(new LgaLookup.LgaUnavailableException("down", null));
    assertThat(enrichment.enrich("S")).isFalse();
    verify(sites).markLgaChecked("S", NOW);
    verify(sites, never()).setLga(any(), any(), any());
  }

  @Test
  void enrich_missingSiteAndRetryAndEvent() {
    when(sites.location("GONE")).thenReturn(Optional.empty());
    assertThat(enrichment.enrich("GONE")).isFalse();
    when(sites.pendingLga(NOW.minusSeconds(10), LgaEnrichmentService.BATCH))
        .thenReturn(List.of("GONE"));
    enrichment.retryPending();
    verify(sites).pendingLga(NOW.minusSeconds(10), LgaEnrichmentService.BATCH);
    enrichment.onSiteCreated(new SiteCreated("GONE"));
    new PartitionMaintenance(telemetry).run();
    verify(telemetry).maintainPartitions();
  }
}
