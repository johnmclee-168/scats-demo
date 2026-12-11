package dev.johnlee.scatsdemo.siteapi.domain;

/**
 * A WGS84 bounding box {@code minLon,minLat,maxLon,maxLat} for map-view queries. Limited to 4
 * square degrees so a single request cannot scan the whole world.
 */
public record BoundingBox(double minLon, double minLat, double maxLon, double maxLat) {

  static final double MAX_AREA_SQ_DEG = 4.0;

  public BoundingBox {
    GeoPoint.checkLon("bbox", minLon);
    GeoPoint.checkLon("bbox", maxLon);
    GeoPoint.checkLat("bbox", minLat);
    GeoPoint.checkLat("bbox", maxLat);
    if (minLon >= maxLon || minLat >= maxLat) {
      throw new InvalidRequestException("bbox", "min values must be less than max values");
    }
    if ((maxLon - minLon) * (maxLat - minLat) > MAX_AREA_SQ_DEG) {
      throw new InvalidRequestException(
          "bbox", "area must not exceed " + MAX_AREA_SQ_DEG + " square degrees");
    }
  }

  /** Parses {@code minLon,minLat,maxLon,maxLat}; {@code null} or blank means no box. */
  public static BoundingBox parse(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String[] parts = value.split(",");
    if (parts.length != 4) {
      throw new InvalidRequestException("bbox", "expected minLon,minLat,maxLon,maxLat");
    }
    try {
      return new BoundingBox(
          Double.parseDouble(parts[0].trim()),
          Double.parseDouble(parts[1].trim()),
          Double.parseDouble(parts[2].trim()),
          Double.parseDouble(parts[3].trim()));
    } catch (NumberFormatException e) {
      throw new InvalidRequestException("bbox", "values must be numbers");
    }
  }
}
