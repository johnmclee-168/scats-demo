package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.BoundingBox;
import dev.johnlee.scatsdemo.siteapi.domain.ConflictException;
import dev.johnlee.scatsdemo.siteapi.domain.GeoPoint;
import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.siteapi.domain.Mode;
import dev.johnlee.scatsdemo.siteapi.domain.Models.NewSite;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteDetail;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SitePage;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteStatus;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteSummary;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import dev.johnlee.scatsdemo.siteapi.domain.Paging;
import dev.johnlee.scatsdemo.siteapi.domain.PreconditionFailedException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Use cases for sites: queries, creation (with async LGA enrichment), updates and deletion. */
@Service
public class SiteService {

  static final int MAX_NEAREST = 50;

  private final SiteRepository sites;
  private final RegionRepository regions;
  private final AuditLog audit;
  private final ApplicationEventPublisher events;

  public SiteService(
      SiteRepository sites,
      RegionRepository regions,
      AuditLog audit,
      ApplicationEventPublisher events) {
    this.sites = sites;
    this.regions = regions;
    this.audit = audit;
    this.events = events;
  }

  @Transactional(readOnly = true)
  public SitePage find(String bbox, String mode, String regionId, String cursor, Integer limit) {
    return sites.find(
        BoundingBox.parse(bbox),
        Mode.parseFilter(mode),
        regionId == null || regionId.isBlank() ? null : regionId,
        Paging.decode(cursor),
        Paging.limit(limit));
  }

  @Transactional(readOnly = true)
  public List<SiteSummary> nearest(double lat, double lon, Integer k) {
    int count = k == null ? 5 : k;
    if (count < 1 || count > MAX_NEAREST) {
      throw new InvalidRequestException("k", "must be between 1 and " + MAX_NEAREST);
    }
    return sites.nearest(new GeoPoint(lat, lon), count);
  }

  @Transactional(readOnly = true)
  public SiteDetail get(String siteId) {
    return sites.detail(siteId).orElseThrow(() -> new NotFoundException("site", siteId));
  }

  @Transactional(readOnly = true)
  public SiteStatus status(String siteId) {
    return sites.status(siteId).orElseThrow(() -> new NotFoundException("site", siteId));
  }

  @Transactional
  public SiteDetail create(NewSite site, String actorSub) {
    validateIds(site);
    if (!regions.exists(site.regionId())) {
      throw new InvalidRequestException(
          "regionId", "region '" + site.regionId() + "' does not exist");
    }
    if (sites.exists(site.siteId())) {
      throw new ConflictException("site '" + site.siteId() + "' already exists");
    }
    sites.insert(site);
    audit.record(
        actorSub, "site.create", "site:" + site.siteId(), Map.of("regionId", site.regionId()));
    events.publishEvent(new SiteCreated(site.siteId()));
    return sites.detail(site.siteId()).orElseThrow();
  }

  @Transactional
  public SiteDetail rename(String siteId, String name, Long ifMatchVersion, String actorSub) {
    if (ifMatchVersion == null) {
      throw PreconditionFailedException.missingIfMatch();
    }
    if (name == null || name.isBlank() || name.length() > 200) {
      throw new InvalidRequestException("name", "must be 1 to 200 characters");
    }
    if (!sites.exists(siteId)) {
      throw new NotFoundException("site", siteId);
    }
    if (!sites.updateName(siteId, name.strip(), ifMatchVersion)) {
      throw PreconditionFailedException.stale(siteId, ifMatchVersion);
    }
    audit.record(actorSub, "site.rename", "site:" + siteId, Map.of("name", name.strip()));
    return sites.detail(siteId).orElseThrow();
  }

  @Transactional
  public void delete(String siteId, String actorSub) {
    if (!sites.delete(siteId)) {
      throw new NotFoundException("site", siteId);
    }
    audit.record(actorSub, "site.delete", "site:" + siteId, Map.of());
  }

  /** Every child id must belong to its parent so ids stay readable and unique per site. */
  private static void validateIds(NewSite site) {
    if (site.approaches() == null || site.approaches().isEmpty()) {
      throw new InvalidRequestException("approaches", "at least one approach is required");
    }
    Set<String> seen = new HashSet<>();
    site.approaches()
        .forEach(
            a -> {
              if (!a.approachId().startsWith(site.siteId() + "-") || !seen.add(a.approachId())) {
                throw new InvalidRequestException(
                    "approaches", "approach ids must be unique and start with the site id");
              }
              if (!List.of("N", "S", "E", "W").contains(a.direction())) {
                throw new InvalidRequestException("approaches", "direction must be N, S, E or W");
              }
              a.detectors()
                  .forEach(
                      d -> {
                        if (!d.detectorId().startsWith(a.approachId() + "-")
                            || !seen.add(d.detectorId())) {
                          throw new InvalidRequestException(
                              "approaches",
                              "detector ids must be unique and start with the approach id");
                        }
                      });
            });
  }
}
