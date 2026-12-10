package dev.johnlee.scatsdemo.siteapi.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

/** Claims from Keycloak and Cognito map to the same authorities; roles follow the hierarchy. */
class ClaimsAuthoritiesTest {

  private static List<String> names(java.util.Collection<GrantedAuthority> a) {
    return a.stream().map(GrantedAuthority::getAuthority).toList();
  }

  @Test
  void keycloak_scopesAndRealmRoles() {
    var claims =
        Map.<String, Object>of(
            "scope",
            "openid sites:read notes:write",
            "realm_access",
            Map.of("roles", List.of("operator", "offline")));
    assertThat(names(new ClaimsAuthorities("").from(claims)))
        .containsExactly(
            "SCOPE_openid",
            "SCOPE_sites:read",
            "SCOPE_notes:write",
            "ROLE_viewer",
            "ROLE_operator");
  }

  @Test
  void cognito_prefixedScopesAndGroups() {
    var claims =
        Map.<String, Object>of(
            "scope", "scats-demo/sites:read", "cognito:groups", List.of("admin"));
    assertThat(names(new ClaimsAuthorities("scats-demo/").from(claims)))
        .containsExactly("SCOPE_sites:read", "ROLE_viewer", "ROLE_operator", "ROLE_admin");
  }

  @Test
  void noScopesOrRoles() {
    assertThat(new ClaimsAuthorities(null).from(Map.of("scope", " "))).isEmpty();
    assertThat(ClaimsAuthorities.expand(List.of("unknown"))).isEmpty();
  }

  @Test
  void etags_formatAndParse() {
    assertThat(ETags.of(3)).isEqualTo("\"3\"");
    assertThat(ETags.parseIfMatch("\"3\"")).isEqualTo(3L);
    assertThat(ETags.parseIfMatch("4")).isEqualTo(4L);
    assertThat(ETags.parseIfMatch(null)).isNull();
    assertThatThrownBy(() -> ETags.parseIfMatch("W/\"3\""))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> ETags.parseIfMatch("\"abc\""))
        .isInstanceOf(InvalidRequestException.class);
  }
}
