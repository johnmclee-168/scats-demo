package dev.johnlee.scatsdemo.siteapi.domain;

import java.util.UUID;

/** Validation for alert acknowledgements: the alert id and an optional comment (up to 500). */
public final class Acknowledgement {

  public static final int MAX_COMMENT = 500;

  private Acknowledgement() {}

  /** Trimmed comment, or null when blank or absent. */
  public static String comment(String comment) {
    if (comment == null || comment.isBlank()) {
      return null;
    }
    String trimmed = comment.strip();
    if (trimmed.length() > MAX_COMMENT) {
      throw new InvalidRequestException(
          "comment", "must be at most " + MAX_COMMENT + " characters");
    }
    return trimmed;
  }

  public static UUID alertId(String id) {
    try {
      return UUID.fromString(id);
    } catch (IllegalArgumentException | NullPointerException e) {
      throw new InvalidRequestException("alertId", "must be a UUID");
    }
  }
}
