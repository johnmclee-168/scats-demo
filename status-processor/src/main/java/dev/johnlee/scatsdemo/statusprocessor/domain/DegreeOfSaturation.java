package dev.johnlee.scatsdemo.statusprocessor.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Simplified degree-of-saturation estimate for the demo: the share of time a detector is occupied,
 * divided by the share of the cycle that is green for its movement, capped at 1.5. A documented
 * simplification for synthetic data, not a real traffic-control algorithm.
 */
public final class DegreeOfSaturation {

  public static final double DEFAULT_GREEN_RATIO = 0.5;
  public static final double MIN_GREEN_RATIO = 0.05;
  public static final double CAP = 1.5;

  private DegreeOfSaturation() {}

  public static BigDecimal estimate(double occupancyPct, Double greenRatio) {
    double green = greenRatio == null ? DEFAULT_GREEN_RATIO : Math.max(MIN_GREEN_RATIO, greenRatio);
    double occupied = Math.clamp(occupancyPct, 0.0, 100.0) / 100.0;
    double ds = Math.min(CAP, occupied / green);
    return BigDecimal.valueOf(ds).setScale(3, RoundingMode.HALF_UP);
  }
}
