package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.ConflictException;
import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Region;
import dev.johnlee.scatsdemo.siteapi.domain.Models.RegionHealth;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Use cases for regions: list, health, create and delete (admin). */
@Service
public class RegionService {

  private final RegionRepository regions;
  private final AuditLog audit;

  public RegionService(RegionRepository regions, AuditLog audit) {
    this.regions = regions;
    this.audit = audit;
  }

  @Transactional(readOnly = true)
  public List<Region> list() {
    return regions.list();
  }

  @Transactional(readOnly = true)
  public RegionHealth health(String regionId) {
    return regions.health(regionId).orElseThrow(() -> new NotFoundException("region", regionId));
  }

  @Transactional
  public void create(String regionId, String name, String actorSub) {
    if (regionId == null || !regionId.matches("[A-Za-z0-9-]{2,64}")) {
      throw new InvalidRequestException("regionId", "2 to 64 letters, digits or hyphens");
    }
    if (name == null || name.isBlank() || name.length() > 200) {
      throw new InvalidRequestException("name", "must be 1 to 200 characters");
    }
    if (regions.exists(regionId)) {
      throw new ConflictException("region '" + regionId + "' already exists");
    }
    regions.insert(regionId, name.strip());
    audit.record(actorSub, "region.create", "region:" + regionId, Map.of());
  }

  @Transactional
  public void delete(String regionId, String actorSub) {
    if (!regions.delete(regionId)) {
      throw new NotFoundException("region", regionId);
    }
    audit.record(actorSub, "region.delete", "region:" + regionId, Map.of());
  }
}
