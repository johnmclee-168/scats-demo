package dev.johnlee.scatsdemo.siteapi.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.johnlee.scatsdemo.siteapi.domain.ConflictException;
import dev.johnlee.scatsdemo.siteapi.domain.GeoPoint;
import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.siteapi.domain.Mode;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Approach;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Detector;
import dev.johnlee.scatsdemo.siteapi.domain.Models.NewSite;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteDetail;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SitePage;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteStatus;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteSummary;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import dev.johnlee.scatsdemo.siteapi.domain.Paging;
import dev.johnlee.scatsdemo.siteapi.domain.PreconditionFailedException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** Site use cases: query parsing, creation rules, optimistic locking and deletion. */
class SiteServiceTest {

  static final Instant T = Instant.parse("2026-12-10T00:00:00Z");
  final SiteRepository sites = mock(SiteRepository.class);
  final RegionRepository regions = mock(RegionRepository.class);
  final AuditLog audit = mock(AuditLog.class);
  final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  final SiteService service = new SiteService(sites, regions, audit, events);

  static SiteSummary summary(String id, long version) {
    return new SiteSummary(id, "R01", "n", -33.8, 151.0, null, Mode.MASTERLINK, T, 0, 0, version);
  }

  static NewSite newSite(String id) {
    return new NewSite(
        id,
        "R01",
        "name",
        new GeoPoint(-33.8, 151.0),
        List.of(new Approach(id + "-A1", "N", List.of(new Detector(id + "-A1-D1", true)))));
  }

  @Test
  void find_parsesFiltersAndCursor() {
    var page = new SitePage(List.of(), null);
    when(sites.find(any(), eq(Mode.FLEXILINK), eq("R02"), eq("R02-S001"), eq(10))).thenReturn(page);
    assertThat(service.find("150,-34,151,-33", "flexilink", "R02", Paging.encode("R02-S001"), 10))
        .isSameAs(page);
    when(sites.find(null, null, null, null, 100)).thenReturn(page);
    assertThat(service.find(null, null, " ", null, null)).isSameAs(page);
  }

  @Test
  void nearest_validatesK() {
    when(sites.nearest(any(), eq(5))).thenReturn(List.of(summary("A", 0)));
    assertThat(service.nearest(-33.8, 151.0, null)).hasSize(1);
    assertThatThrownBy(() -> service.nearest(-33.8, 151.0, 0))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> service.nearest(-33.8, 151.0, 51))
        .isInstanceOf(InvalidRequestException.class);
  }

  @Test
  void getAndStatus_notFound() {
    when(sites.detail("X")).thenReturn(Optional.empty());
    when(sites.status("X")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.get("X")).isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> service.status("X")).isInstanceOf(NotFoundException.class);
    var status = new SiteStatus("S", Mode.FLEXILINK, T, T, T, 1);
    when(sites.status("S")).thenReturn(Optional.of(status));
    assertThat(service.status("S")).isEqualTo(status);
  }

  @Test
  void create_insertsAuditsAndPublishesEvent() {
    var detail = new SiteDetail(summary("S1", 0), List.of());
    when(regions.exists("R01")).thenReturn(true);
    when(sites.detail("S1")).thenReturn(Optional.of(detail));
    assertThat(service.create(newSite("S1"), "admin-sub")).isEqualTo(detail);
    verify(sites).insert(any());
    verify(audit).record(eq("admin-sub"), eq("site.create"), eq("site:S1"), any());
    verify(events).publishEvent(new SiteCreated("S1"));
  }

  @Test
  void create_rejectsUnknownRegionDuplicateAndBadIds() {
    when(regions.exists("R01")).thenReturn(false);
    assertThatThrownBy(() -> service.create(newSite("S1"), "a")).hasMessageContaining("region");
    when(regions.exists("R01")).thenReturn(true);
    when(sites.exists("S1")).thenReturn(true);
    assertThatThrownBy(() -> service.create(newSite("S1"), "a"))
        .isInstanceOf(ConflictException.class);
    var badApproach =
        new NewSite(
            "S2", "R01", "n", new GeoPoint(0, 0), List.of(new Approach("X-A1", "N", List.of())));
    assertThatThrownBy(() -> service.create(badApproach, "a")).hasMessageContaining("approach ids");
    var badDirection =
        new NewSite(
            "S2", "R01", "n", new GeoPoint(0, 0), List.of(new Approach("S2-A1", "Q", List.of())));
    assertThatThrownBy(() -> service.create(badDirection, "a")).hasMessageContaining("direction");
    var badDetector =
        new NewSite(
            "S2",
            "R01",
            "n",
            new GeoPoint(0, 0),
            List.of(new Approach("S2-A1", "N", List.of(new Detector("Z-D1", false)))));
    assertThatThrownBy(() -> service.create(badDetector, "a")).hasMessageContaining("detector ids");
    var noApproaches = new NewSite("S2", "R01", "n", new GeoPoint(0, 0), List.of());
    assertThatThrownBy(() -> service.create(noApproaches, "a"))
        .hasMessageContaining("at least one");
    verify(sites, never()).insert(any());
  }

  @Test
  void rename_optimisticLocking() {
    assertThatThrownBy(() -> service.rename("S", "n", null, "a"))
        .isInstanceOfSatisfying(
            PreconditionFailedException.class, e -> assertThat(e.missing()).isTrue());
    assertThatThrownBy(() -> service.rename("S", " ", 0L, "a"))
        .isInstanceOf(InvalidRequestException.class);
    when(sites.exists("S")).thenReturn(false);
    assertThatThrownBy(() -> service.rename("S", "n", 0L, "a"))
        .isInstanceOf(NotFoundException.class);
    when(sites.exists("S")).thenReturn(true);
    when(sites.updateName("S", "n", 0L)).thenReturn(false);
    assertThatThrownBy(() -> service.rename("S", "n", 0L, "a"))
        .isInstanceOfSatisfying(
            PreconditionFailedException.class, e -> assertThat(e.missing()).isFalse());
    when(sites.updateName("S", "n", 1L)).thenReturn(true);
    when(sites.detail("S")).thenReturn(Optional.of(new SiteDetail(summary("S", 2), List.of())));
    assertThat(service.rename("S", " n ", 1L, "a").site().version()).isEqualTo(2);
  }

  @Test
  void delete_auditsOrThrowsNotFound() {
    when(sites.delete("S")).thenReturn(true);
    service.delete("S", "a");
    verify(audit).record(eq("a"), eq("site.delete"), eq("site:S"), any());
    assertThatThrownBy(() -> service.delete("X", "a")).isInstanceOf(NotFoundException.class);
  }
}
