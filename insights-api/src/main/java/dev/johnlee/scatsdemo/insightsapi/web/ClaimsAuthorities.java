package dev.johnlee.scatsdemo.insightsapi.web;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Maps token claims from either identity provider to Spring authorities:
 *
 * <ul>
 *   <li>scopes from {@code scope} (space separated); a resource-server prefix such as Cognito's
 *       {@code scats-demo/} is stripped, so both providers yield {@code SCOPE_sites:read};
 *   <li>roles from Keycloak {@code realm_access.roles} or Cognito {@code cognito:groups}, expanded
 *       by the hierarchy admin &gt; operator &gt; viewer into {@code ROLE_*}.
 * </ul>
 */
public final class ClaimsAuthorities {

  static final List<String> ROLE_ORDER = List.of("viewer", "operator", "admin");

  private final String scopePrefix;

  public ClaimsAuthorities(String scopePrefix) {
    this.scopePrefix = scopePrefix == null ? "" : scopePrefix;
  }

  public Collection<GrantedAuthority> from(Map<String, Object> claims) {
    Set<GrantedAuthority> out = new LinkedHashSet<>();
    Object scope = claims.get("scope");
    if (scope instanceof String s && !s.isBlank()) {
      for (String value : s.trim().split("\\s+")) {
        String name =
            !scopePrefix.isEmpty() && value.startsWith(scopePrefix)
                ? value.substring(scopePrefix.length())
                : value;
        out.add(new SimpleGrantedAuthority("SCOPE_" + name));
      }
    }
    for (String role : expand(roles(claims))) {
      out.add(new SimpleGrantedAuthority("ROLE_" + role));
    }
    return out;
  }

  static List<String> roles(Map<String, Object> claims) {
    List<String> roles = new ArrayList<>();
    if (claims.get("realm_access") instanceof Map<?, ?> realm
        && realm.get("roles") instanceof Collection<?> r) {
      r.forEach(x -> roles.add(String.valueOf(x)));
    }
    if (claims.get("cognito:groups") instanceof Collection<?> groups) {
      groups.forEach(x -> roles.add(String.valueOf(x)));
    }
    return roles;
  }

  /** A role implies every lower role in {@link #ROLE_ORDER}; unknown roles are ignored. */
  static List<String> expand(List<String> roles) {
    int highest = roles.stream().mapToInt(ROLE_ORDER::indexOf).max().orElse(-1);
    return highest < 0 ? List.of() : ROLE_ORDER.subList(0, highest + 1);
  }
}
