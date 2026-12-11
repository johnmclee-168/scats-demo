package dev.johnlee.scatsdemo.siteapi.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import dev.johnlee.scatsdemo.siteapi.app.LgaLookup;
import dev.johnlee.scatsdemo.siteapi.domain.GeoPoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** ArcGIS feature-service query: request shape, feature parsing, in-body and HTTP errors. */
class ArcGisLgaClientTest {

  static final String LAYER = "http://arcgis.test/FeatureServer/0";
  MockRestServiceServer server;
  ArcGisLgaClient client;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder();
    server = MockRestServiceServer.bindTo(builder).build();
    client = new ArcGisLgaClient(builder.build(), LAYER, "lganame");
  }

  @Test
  void lgaAt_sendsPointQueryAndReadsAttribute() {
    server
        .expect(requestTo(startsWith(LAYER + "/query")))
        .andExpect(queryParam("geometry", "151.0%2C-33.8"))
        .andExpect(queryParam("spatialRel", "esriSpatialRelIntersects"))
        .andRespond(
            withSuccess(
                "{\"features\":[{\"attributes\":{\"lganame\":\"City of Parramatta\"}}]}",
                MediaType.APPLICATION_JSON));
    assertThat(client.lgaAt(new GeoPoint(-33.8, 151.0))).isEqualTo("City of Parramatta");
  }

  @Test
  void lgaAt_noFeatureIsNone() {
    server
        .expect(requestTo(startsWith(LAYER)))
        .andRespond(withSuccess("{\"features\":[]}", MediaType.APPLICATION_JSON));
    assertThat(client.lgaAt(new GeoPoint(0, 0))).isEqualTo(LgaLookup.NONE);
  }

  @Test
  void lgaAt_errorsAreUnavailable() {
    server
        .expect(requestTo(startsWith(LAYER)))
        .andRespond(withSuccess("{\"error\":{\"code\":400}}", MediaType.APPLICATION_JSON));
    assertThatThrownBy(() -> client.lgaAt(new GeoPoint(0, 0)))
        .isInstanceOf(LgaLookup.LgaUnavailableException.class);
    server.reset();
    server.expect(requestTo(startsWith(LAYER))).andRespond(withServerError());
    assertThatThrownBy(() -> client.lgaAt(new GeoPoint(0, 0)))
        .isInstanceOf(LgaLookup.LgaUnavailableException.class);
  }
}
