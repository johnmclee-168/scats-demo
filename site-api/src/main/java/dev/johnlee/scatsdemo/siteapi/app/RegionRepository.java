package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.Models.Region;
import dev.johnlee.scatsdemo.siteapi.domain.Models.RegionHealth;
import java.util.List;
import java.util.Optional;

/** Port for regions and their health. */
public interface RegionRepository {

  List<Region> list();

  boolean exists(String regionId);

  void insert(String regionId, String name);

  boolean delete(String regionId);

  Optional<RegionHealth> health(String regionId);
}
