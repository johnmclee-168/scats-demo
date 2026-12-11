package dev.johnlee.scatsdemo.siteapi.domain;

/** The requested resource does not exist; rendered as a 404 problem detail. */
public class NotFoundException extends RuntimeException {

  public NotFoundException(String resource, String id) {
    super(resource + " '" + id + "' not found");
  }
}
