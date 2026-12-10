package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.BoundingBox;
import dev.johnlee.scatsdemo.siteapi.domain.GeoPoint;
import dev.johnlee.scatsdemo.siteapi.domain.Mode;
import dev.johnlee.scatsdemo.siteapi.domain.Models.NewSite;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteDetail;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SitePage;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteStatus;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteSummary;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port for site persistence (implemented with native PostGIS SQL in the adapter package). */
public interface SiteRepository {

  SitePage find(BoundingBox bbox, Mode mode, String regionId, String afterSiteId, int limit);

  List<SiteSummary> nearest(GeoPoint point, int k);

  Optional<SiteDetail> detail(String siteId);

  Optional<SiteStatus> status(String siteId);

  /** Inserts the site, its approaches, detectors and an initial MASTERLINK status. */
  void insert(NewSite site);

  boolean exists(String siteId);

  /** Updates the name if the version matches; returns false when the version is stale. */
  boolean updateName(String siteId, String name, long expectedVersion);

  boolean delete(String siteId);

  Optional<GeoPoint> location(String siteId);

  /** Sites whose LGA is unknown and that were not checked since {@code checkedBefore}. */
  List<String> pendingLga(Instant checkedBefore, int limit);

  void setLga(String siteId, String lga, Instant checkedAt);

  void markLgaChecked(String siteId, Instant checkedAt);
}
