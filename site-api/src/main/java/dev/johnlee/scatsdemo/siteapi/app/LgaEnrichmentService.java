package dev.johnlee.scatsdemo.siteapi.app;

import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Fills in a site's local government area from the ArcGIS feature service without ever blocking the
 * write (FR-05, NFR-12): enrichment runs after the creating transaction commits, and failed lookups
 * are retried by a scheduler with a back-off.
 */
@Service
public class LgaEnrichmentService {

  private static final Logger log = LoggerFactory.getLogger(LgaEnrichmentService.class);
  static final int BATCH = 50;

  private final SiteRepository sites;
  private final LgaLookup lookup;
  private final Clock clock;
  private final Duration backoff;

  public LgaEnrichmentService(
      SiteRepository sites,
      LgaLookup lookup,
      Clock clock,
      @Value("${app.lga.retry-backoff:PT10S}") Duration backoff) {
    this.sites = sites;
    this.lookup = lookup;
    this.clock = clock;
    this.backoff = backoff;
  }

  @Async
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onSiteCreated(SiteCreated event) {
    enrich(event.siteId());
  }

  @Scheduled(
      fixedDelayString = "${app.lga.retry-interval:PT10S}",
      initialDelayString = "${app.lga.initial-delay:PT5S}")
  public void retryPending() {
    sites.pendingLga(clock.instant().minus(backoff), BATCH).forEach(this::enrich);
  }

  /** Returns true when the LGA was resolved (including "no LGA here"). */
  public boolean enrich(String siteId) {
    var location = sites.location(siteId);
    if (location.isEmpty()) {
      return false;
    }
    try {
      sites.setLga(siteId, lookup.lgaAt(location.get()), clock.instant());
      return true;
    } catch (LgaLookup.LgaUnavailableException e) {
      log.warn("LGA lookup unavailable for {}; will retry: {}", siteId, e.getMessage());
      sites.markLgaChecked(siteId, clock.instant());
      return false;
    }
  }
}
