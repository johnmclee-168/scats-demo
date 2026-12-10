package dev.johnlee.scatsdemo.siteapi.domain;

/**
 * Optimistic locking failure: the {@code If-Match} version is stale (412), or the header is missing
 * on an update that requires it (428).
 */
public class PreconditionFailedException extends RuntimeException {

  private final boolean missing;

  private PreconditionFailedException(String message, boolean missing) {
    super(message);
    this.missing = missing;
  }

  public static PreconditionFailedException stale(String id, long expected) {
    return new PreconditionFailedException(
        "site '" + id + "' was modified; version " + expected + " is stale", false);
  }

  public static PreconditionFailedException missingIfMatch() {
    return new PreconditionFailedException(
        "If-Match header with the current version is required", true);
  }

  public boolean missing() {
    return missing;
  }
}
