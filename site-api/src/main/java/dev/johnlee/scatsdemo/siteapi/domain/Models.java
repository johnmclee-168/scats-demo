package dev.johnlee.scatsdemo.siteapi.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read and write models of the Site API (plain data, no behaviour). */
public final class Models {

  private Models() {}

  /** A site with its live status, for lists and the map. */
  public record SiteSummary(
      String siteId,
      String regionId,
      String name,
      double lat,
      double lon,
      String lga,
      Mode mode,
      Instant modeSince,
      int faultyDetectors,
      int openAlerts,
      long version) {}

  /** A site with its approaches and detectors (fetched in one query, no N+1). */
  public record SiteDetail(SiteSummary site, List<Approach> approaches) {}

  public record Approach(String approachId, String direction, List<Detector> detectors) {}

  public record Detector(String detectorId, boolean strategic) {}

  /** A page of sites with an opaque keyset cursor for the next page (null on the last page). */
  public record SitePage(List<SiteSummary> items, String nextCursor) {}

  public record NewSite(
      String siteId, String regionId, String name, GeoPoint location, List<Approach> approaches) {}

  public record Region(
      String regionId, String name, String linkState, Instant lastHeartbeatAt, int siteCount) {}

  public record RegionHealth(
      String regionId,
      String linkState,
      Instant lastHeartbeatAt,
      Map<Mode, Integer> sitesByMode,
      int openAlerts) {}

  public record SiteStatus(
      String siteId,
      Mode mode,
      Instant modeSince,
      Instant lastEventTime,
      Instant lastHeartbeatAt,
      int faultyDetectors) {}

  public record CountPoint(
      Instant intervalStart,
      int intervalSeconds,
      int volume,
      BigDecimal occupancyPct,
      BigDecimal ds,
      String qualityFlag,
      BigDecimal rollingAvgVolume) {}

  /** An alert; the acknowledgement fields are null until an operator acknowledges it. */
  public record Alert(
      UUID alertId,
      String siteId,
      String type,
      String severity,
      String detail,
      Instant openedAt,
      Instant closedAt,
      Instant acknowledgedAt,
      String acknowledgedBy,
      String ackComment) {}

  /** {@code authorName} is the display name at the time of writing (null for older notes). */
  public record Note(
      UUID noteId,
      String siteId,
      String authorSub,
      String authorName,
      String text,
      Instant createdAt) {}

  /** The authenticated user behind a write: token subject plus a display name. */
  public record Actor(String sub, String name) {}

  /** Result of an idempotent note write: {@code created} is false for a replayed request. */
  public record NoteResult(Note note, boolean created) {}
}
