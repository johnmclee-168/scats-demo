package dev.johnlee.scatsdemo.siteapi.domain;

/** A request parameter or body field failed validation; rendered as a 400 problem detail. */
public class InvalidRequestException extends RuntimeException {

  private final String field;

  public InvalidRequestException(String field, String message) {
    super(field + ": " + message);
    this.field = field;
  }

  public String field() {
    return field;
  }

  public String reason() {
    return getMessage().substring(field.length() + 2);
  }
}
