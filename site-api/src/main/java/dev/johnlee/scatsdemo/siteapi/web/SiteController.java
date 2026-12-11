package dev.johnlee.scatsdemo.siteapi.web;

import dev.johnlee.scatsdemo.siteapi.app.SiteService;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteDetail;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SitePage;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteStatus;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteSummary;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Sites: map-view queries, nearest sites, detail with ETag, status, and admin writes. */
@RestController
@RequestMapping("/v1/sites")
public class SiteController {

  private final SiteService sites;

  public SiteController(SiteService sites) {
    this.sites = sites;
  }

  @GetMapping
  public SitePage list(
      @RequestParam(required = false) String bbox,
      @RequestParam(required = false) String mode,
      @RequestParam(required = false) String regionId,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer limit) {
    return sites.find(bbox, mode, regionId, cursor, limit);
  }

  @GetMapping("/nearest")
  public List<SiteSummary> nearest(
      @RequestParam double lat,
      @RequestParam double lon,
      @RequestParam(required = false) Integer k) {
    return sites.nearest(lat, lon, k);
  }

  @GetMapping("/{siteId}")
  public ResponseEntity<SiteDetail> get(@PathVariable String siteId) {
    SiteDetail detail = sites.get(siteId);
    return ResponseEntity.ok().eTag(ETags.of(detail.site().version())).body(detail);
  }

  @GetMapping("/{siteId}/status")
  public SiteStatus status(@PathVariable String siteId) {
    return sites.status(siteId);
  }

  @PostMapping
  public ResponseEntity<SiteDetail> create(
      @Valid @RequestBody Requests.CreateSite body, @AuthenticationPrincipal Jwt jwt) {
    SiteDetail detail = sites.create(body.toNewSite(), jwt.getSubject());
    return ResponseEntity.created(URI.create("/v1/sites/" + detail.site().siteId()))
        .eTag(ETags.of(detail.site().version()))
        .body(detail);
  }

  @PatchMapping("/{siteId}")
  public ResponseEntity<SiteDetail> rename(
      @PathVariable String siteId,
      @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody Requests.RenameSite body,
      @AuthenticationPrincipal Jwt jwt) {
    SiteDetail detail =
        sites.rename(siteId, body.name(), ETags.parseIfMatch(ifMatch), jwt.getSubject());
    return ResponseEntity.ok().eTag(ETags.of(detail.site().version())).body(detail);
  }

  @DeleteMapping("/{siteId}")
  public ResponseEntity<Void> delete(
      @PathVariable String siteId, @AuthenticationPrincipal Jwt jwt) {
    sites.delete(siteId, jwt.getSubject());
    return ResponseEntity.noContent().build();
  }
}
