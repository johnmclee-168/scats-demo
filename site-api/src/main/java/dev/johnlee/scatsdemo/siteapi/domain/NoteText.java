package dev.johnlee.scatsdemo.siteapi.domain;

/** Validation for operator notes: trimmed, 1 to 2,000 characters. */
public final class NoteText {

  public static final int MAX_LENGTH = 2000;

  private NoteText() {}

  public static String validate(String text) {
    String trimmed = text == null ? "" : text.strip();
    if (trimmed.isEmpty() || trimmed.length() > MAX_LENGTH) {
      throw new InvalidRequestException("text", "must be 1 to " + MAX_LENGTH + " characters");
    }
    return trimmed;
  }

  /** Idempotency keys: 8 to 128 visible ASCII characters (for example a UUID). */
  public static String idempotencyKey(String key) {
    if (key == null || !key.matches("[\\x21-\\x7E]{8,128}")) {
      throw new InvalidRequestException(
          "Idempotency-Key", "header is required: 8 to 128 visible ASCII characters");
    }
    return key;
  }
}
