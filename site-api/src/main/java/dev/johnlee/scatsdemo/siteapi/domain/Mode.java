package dev.johnlee.scatsdemo.siteapi.domain;

/**
 * Operating mode of a site: MASTERLINK (adaptive, under region control), FLEXILINK (fallback
 * time-of-day plans when the region link is lost), ISOLATED (local actuated) or FLASH.
 */
public enum Mode {
  MASTERLINK,
  FLEXILINK,
  ISOLATED,
  FLASH;

  /** Parses an optional mode filter; {@code null} or blank means "any". */
  public static Mode parseFilter(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return Mode.valueOf(value.trim().toUpperCase());
    } catch (IllegalArgumentException e) {
      throw new InvalidRequestException(
          "mode", "must be one of MASTERLINK, FLEXILINK, ISOLATED, FLASH");
    }
  }
}
