package dev.johnlee.scatsdemo.siteapi.domain;

/** A WGS84 point (SRID 4326). GeoJSON order is [lon, lat]; this type names both explicitly. */
public record GeoPoint(double lat, double lon) {

  public GeoPoint {
    checkLat("lat", lat);
    checkLon("lon", lon);
  }

  static void checkLat(String field, double lat) {
    if (Double.isNaN(lat) || lat < -90 || lat > 90) {
      throw new InvalidRequestException(field, "latitude must be between -90 and 90");
    }
  }

  static void checkLon(String field, double lon) {
    if (Double.isNaN(lon) || lon < -180 || lon > 180) {
      throw new InvalidRequestException(field, "longitude must be between -180 and 180");
    }
  }
}
