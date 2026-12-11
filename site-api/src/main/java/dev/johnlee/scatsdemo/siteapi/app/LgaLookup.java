package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.GeoPoint;

/** Port for the ArcGIS feature-service lookup of the local government area at a point. */
public interface LgaLookup {

  /** Value stored when the service answers but no LGA contains the point. */
  String NONE = "UNKNOWN";

  /**
   * Returns the LGA name, or {@link #NONE}.
   *
   * @throws LgaUnavailableException if the service cannot be reached or returns an error
   */
  String lgaAt(GeoPoint point);

  /** The feature service is down or answered with an error; the caller retries later. */
  class LgaUnavailableException extends RuntimeException {
    public LgaUnavailableException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
