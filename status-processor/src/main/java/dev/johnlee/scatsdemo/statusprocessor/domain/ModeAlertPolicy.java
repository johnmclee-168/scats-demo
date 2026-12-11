package dev.johnlee.scatsdemo.statusprocessor.domain;

import java.util.Optional;

/**
 * Which operating modes reported by a controller raise a {@code MODE_CHANGE} alert, and how severe
 * it is. A site that is not under coordinated region control needs an operator's attention:
 *
 * <ul>
 *   <li>{@code FLASH}: fault or safety state, CRITICAL;
 *   <li>{@code ISOLATED}: running local actuated plans without coordination, WARN;
 *   <li>{@code FLEXILINK}: running fallback time-of-day plans, WARN;
 *   <li>{@code MASTERLINK}: normal, no alert (an open one is closed).
 * </ul>
 *
 * Link loss detected by the status processor itself raises its own {@code LINK_LOST} alert.
 */
public final class ModeAlertPolicy {

  public static final String MASTERLINK = "MASTERLINK";

  private ModeAlertPolicy() {}

  /** Severity of the alert for a site now in {@code mode}; empty when the mode needs no alert. */
  public static Optional<String> severityFor(String mode) {
    return switch (mode) {
      case "FLASH" -> Optional.of("CRITICAL");
      case "ISOLATED", "FLEXILINK" -> Optional.of("WARN");
      default -> Optional.empty();
    };
  }
}
