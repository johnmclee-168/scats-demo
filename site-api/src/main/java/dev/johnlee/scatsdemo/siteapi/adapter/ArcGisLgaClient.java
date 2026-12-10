package dev.johnlee.scatsdemo.siteapi.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import dev.johnlee.scatsdemo.siteapi.app.LgaLookup;
import dev.johnlee.scatsdemo.siteapi.domain.GeoPoint;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Looks up the local government area at a point with an ArcGIS feature-service {@code /query}
 * (point geometry, WGS84, intersects). ArcGIS reports some errors as HTTP 200 with an {@code error}
 * object, so both transport and in-body errors mean "unavailable, retry later".
 */
@Component
class ArcGisLgaClient implements LgaLookup {

  private final RestClient http;
  private final String layerUrl;
  private final String field;

  ArcGisLgaClient(
      @Qualifier("arcgisRestClient") RestClient http,
      @Value("${app.arcgis.lga-layer-url}") String layerUrl,
      @Value("${app.arcgis.lga-field:lganame}") String field) {
    this.http = http;
    this.layerUrl = layerUrl;
    this.field = field;
  }

  @Override
  public String lgaAt(GeoPoint point) {
    JsonNode body;
    try {
      body =
          http.get()
              .uri(
                  layerUrl
                      + "/query?geometry={g}&geometryType=esriGeometryPoint&inSR=4326"
                      + "&spatialRel=esriSpatialRelIntersects&outFields={f}&returnGeometry=false&f=json",
                  point.lon() + "," + point.lat(),
                  field)
              .retrieve()
              .body(JsonNode.class);
    } catch (RestClientException e) {
      throw new LgaUnavailableException("ArcGIS request failed", e);
    }
    if (body == null || body.has("error")) {
      throw new LgaUnavailableException("ArcGIS returned an error: " + body, null);
    }
    JsonNode features = body.path("features");
    if (!features.isArray() || features.isEmpty()) {
      return NONE;
    }
    String name = features.get(0).path("attributes").path(field).asText("");
    return name.isBlank() ? NONE : name;
  }
}
