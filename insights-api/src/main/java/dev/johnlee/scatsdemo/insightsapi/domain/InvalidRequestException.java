package dev.johnlee.scatsdemo.insightsapi.domain;

/** Invalid template id or parameter; rendered as a 400 problem detail with a field error. */
public class InvalidRequestException extends RuntimeException {

  private final String field;

  public InvalidRequestException(String field, String message) {
    super(field + ": " + message);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
