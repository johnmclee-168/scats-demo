package dev.johnlee.scatsdemo.siteapi.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.johnlee.scatsdemo.siteapi.domain.Models.Actor;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

/** Display name of the acting user from Keycloak or Cognito claims, falling back to the subject. */
class ActorsTest {

  static Jwt jwt(Map<String, Object> claims) {
    return Jwt.withTokenValue("t")
        .header("alg", "none")
        .subject("sub-1")
        .claims(c -> c.putAll(claims))
        .issuedAt(Instant.EPOCH)
        .expiresAt(Instant.EPOCH.plusSeconds(60))
        .build();
  }

  @Test
  void from_prefersKeycloakPreferredUsername() {
    assertThat(Actors.from(jwt(Map.of("preferred_username", "operator", "username", "x"))))
        .isEqualTo(new Actor("sub-1", "operator"));
  }

  @Test
  void from_usesCognitoUsernameClaims() {
    assertThat(Actors.from(jwt(Map.of("username", "viewer"))).name()).isEqualTo("viewer");
    assertThat(
            Actors.from(jwt(Map.of("cognito:username", "admin", "preferred_username", " "))).name())
        .isEqualTo("admin");
  }

  @Test
  void from_fallsBackToSubject() {
    assertThat(Actors.from(jwt(Map.of("scope", "sites:read"))).name()).isEqualTo("sub-1");
  }
}
