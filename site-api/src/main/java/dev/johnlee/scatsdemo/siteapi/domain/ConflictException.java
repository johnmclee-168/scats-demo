package dev.johnlee.scatsdemo.siteapi.domain;

/** The request conflicts with current state (for example a duplicate id); rendered as 409. */
public class ConflictException extends RuntimeException {

  public ConflictException(String message) {
    super(message);
  }
}
