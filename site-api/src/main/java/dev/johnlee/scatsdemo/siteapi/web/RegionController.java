package dev.johnlee.scatsdemo.siteapi.web;

import dev.johnlee.scatsdemo.siteapi.app.RegionService;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Region;
import dev.johnlee.scatsdemo.siteapi.domain.Models.RegionHealth;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Regions: list, health (sites by mode, link state) and admin create/delete. */
@RestController
@RequestMapping("/v1/regions")
public class RegionController {

  private final RegionService regions;

  public RegionController(RegionService regions) {
    this.regions = regions;
  }

  @GetMapping
  public List<Region> list() {
    return regions.list();
  }

  @GetMapping("/{regionId}/health")
  public RegionHealth health(@PathVariable String regionId) {
    return regions.health(regionId);
  }

  @PostMapping
  public ResponseEntity<Void> create(
      @Valid @RequestBody Requests.CreateRegion body, @AuthenticationPrincipal Jwt jwt) {
    regions.create(body.regionId(), body.name(), jwt.getSubject());
    return ResponseEntity.created(URI.create("/v1/regions/" + body.regionId() + "/health")).build();
  }

  @DeleteMapping("/{regionId}")
  public ResponseEntity<Void> delete(
      @PathVariable String regionId, @AuthenticationPrincipal Jwt jwt) {
    regions.delete(regionId, jwt.getSubject());
    return ResponseEntity.noContent().build();
  }
}
