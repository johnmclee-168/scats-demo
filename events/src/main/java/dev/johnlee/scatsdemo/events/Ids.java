package dev.johnlee.scatsdemo.events;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic identifiers for the seeded demo network, shared by the simulator and the database
 * seed (site-api Flyway migration). Rule: 3 regions x 40 sites x 4 approaches (N, E, S, W); each
 * approach has 1 + ((site + approach) % 2) detectors, which gives 6 detectors per site (720 in
 * total); detector D1 of every approach is strategic. Changing this rule requires changing the seed
 * migration too.
 */
public final class Ids {

  public static final int REGIONS = 3;
  public static final int SITES_PER_REGION = 40;
  public static final List<String> DIRECTIONS = List.of("N", "E", "S", "W");

  private Ids() {}

  public static String region(int r) {
    return "R%02d".formatted(r);
  }

  public static String site(int r, int s) {
    return "%s-S%03d".formatted(region(r), s);
  }

  public static String approach(String siteId, int a) {
    return siteId + "-A" + a;
  }

  public static String detector(String approachId, int d) {
    return approachId + "-D" + d;
  }

  /** Number of detectors on approach {@code a} (1-based) of site number {@code s} (1-based). */
  public static int detectorsOnApproach(int s, int a) {
    return 1 + ((s + a) % 2);
  }

  /** A detector of the seeded network with its site, region and strategic flag. */
  public record SeededDetector(
      String regionId, String siteId, String detectorId, boolean strategic) {}

  /** All detectors of the seeded network in a stable order. */
  public static List<SeededDetector> seededDetectors() {
    List<SeededDetector> out = new ArrayList<>();
    for (int r = 1; r <= REGIONS; r++) {
      for (int s = 1; s <= SITES_PER_REGION; s++) {
        String siteId = site(r, s);
        for (int a = 1; a <= DIRECTIONS.size(); a++) {
          String approachId = approach(siteId, a);
          for (int d = 1; d <= detectorsOnApproach(s, a); d++) {
            out.add(new SeededDetector(region(r), siteId, detector(approachId, d), d == 1));
          }
        }
      }
    }
    return out;
  }
}
