package dev.johnlee.scatsdemo.siteapi.web;

import dev.johnlee.scatsdemo.siteapi.domain.Models.Actor;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The user behind a request: the token subject plus a display name from the first present claim of
 * {@code preferred_username} (Keycloak), {@code username} or {@code cognito:username} (Cognito),
 * falling back to the subject.
 */
final class Actors {

  private static final List<String> NAME_CLAIMS =
      List.of("preferred_username", "username", "cognito:username");

  private Actors() {}

  static Actor from(Jwt jwt) {
    String name =
        NAME_CLAIMS.stream()
            .map(jwt::getClaimAsString)
            .filter(v -> v != null && !v.isBlank())
            .findFirst()
            .orElse(jwt.getSubject());
    return new Actor(jwt.getSubject(), name);
  }
}
