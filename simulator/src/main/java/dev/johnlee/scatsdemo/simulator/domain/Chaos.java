package dev.johnlee.scatsdemo.simulator.domain;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chaos switches for the drills, changed at run time through the control API: region link loss
 * (heartbeats stop and events are buffered until the link returns, then arrive late), stuck and
 * dead detectors, and a percentage of duplicated or delayed events.
 */
public final class Chaos {

  private final Map<String, Instant> linkLostUntil = new ConcurrentHashMap<>();
  private final Map<String, Instant> stuckUntil = new ConcurrentHashMap<>();
  private final Map<String, Instant> deadUntil = new ConcurrentHashMap<>();
  private volatile double duplicatePct;
  private volatile double delayPct;

  public void loseLink(String regionId, Instant until) {
    linkLostUntil.put(regionId, until);
  }

  public void restoreLink(String regionId) {
    linkLostUntil.remove(regionId);
  }

  public boolean isLinkLost(String regionId, Instant now) {
    Instant until = linkLostUntil.get(regionId);
    return until != null && now.isBefore(until);
  }

  /** Regions whose link-loss window has ended at {@code now}; they are removed from the map. */
  public Set<String> expiredLinkLosses(Instant now) {
    Set<String> expired = ConcurrentHashMap.newKeySet();
    linkLostUntil.forEach(
        (region, until) -> {
          if (!now.isBefore(until)) {
            expired.add(region);
          }
        });
    expired.forEach(linkLostUntil::remove);
    return expired;
  }

  public void stick(String detectorId, Instant until) {
    stuckUntil.put(detectorId, until);
  }

  public void kill(String detectorId, Instant until) {
    deadUntil.put(detectorId, until);
  }

  public boolean isStuck(String detectorId, Instant now) {
    Instant until = stuckUntil.get(detectorId);
    return until != null && now.isBefore(until);
  }

  public boolean isDead(String detectorId, Instant now) {
    Instant until = deadUntil.get(detectorId);
    return until != null && now.isBefore(until);
  }

  public void setDuplicatePct(double pct) {
    duplicatePct = Rates.check(pct);
  }

  public void setDelayPct(double pct) {
    delayPct = Rates.check(pct);
  }

  public double duplicatePct() {
    return duplicatePct;
  }

  public double delayPct() {
    return delayPct;
  }

  /** A snapshot for the control API. */
  public Map<String, Object> describe(Instant now) {
    return Map.of(
        "linkLost",
        Set.copyOf(linkLostUntil.keySet().stream().filter(r -> isLinkLost(r, now)).toList()),
        "stuckDetectors",
        Set.copyOf(stuckUntil.keySet().stream().filter(d -> isStuck(d, now)).toList()),
        "deadDetectors",
        Set.copyOf(deadUntil.keySet().stream().filter(d -> isDead(d, now)).toList()),
        "duplicatePct",
        duplicatePct,
        "delayPct",
        delayPct);
  }

  /** Percentage validation shared by the chaos rates. */
  static final class Rates {
    private Rates() {}

    static double check(double pct) {
      if (Double.isNaN(pct) || pct < 0 || pct > 50) {
        throw new IllegalArgumentException("percentage must be between 0 and 50");
      }
      return pct;
    }
  }
}
