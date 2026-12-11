package dev.johnlee.scatsdemo.siteapi.config;

import static org.springframework.security.authorization.AuthorityAuthorizationManager.hasAuthority;
import static org.springframework.security.authorization.AuthorityAuthorizationManager.hasRole;

import dev.johnlee.scatsdemo.siteapi.web.ClaimsAuthorities;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * OAuth 2.0 resource server (FR-11): JWTs are validated against the provider's JWK set and the
 * expected issuer. Reads need scope {@code sites:read}; notes and alert acknowledgements need scope
 * {@code notes:write} AND role operator (both are entries in the operator log); site and region
 * management needs role admin. Everything else is denied.
 */
@Configuration
public class SecurityConfig {

  @Bean
  SecurityFilterChain api(HttpSecurity http, JwtDecoder decoder, ClaimsAuthorities claims)
      throws Exception {
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(jwt -> claims.from(jwt.getClaims()));
    http.csrf(AbstractHttpConfigurer::disable)
        .cors(Customizer.withDefaults())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            a ->
                a.requestMatchers(
                        "/actuator/health/**",
                        "/actuator/info",
                        "/actuator/prometheus",
                        "/openapi.yaml")
                    .permitAll()
                    .requestMatchers(HttpMethod.OPTIONS, "/**")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/v1/sites/*/notes")
                    .access(
                        AuthorizationManagers.allOf(
                            hasAuthority("SCOPE_notes:write"), hasRole("operator")))
                    .requestMatchers(HttpMethod.PUT, "/v1/alerts/*/acknowledgement")
                    .access(
                        AuthorizationManagers.allOf(
                            hasAuthority("SCOPE_notes:write"), hasRole("operator")))
                    .requestMatchers(HttpMethod.POST, "/v1/sites", "/v1/regions")
                    .hasRole("admin")
                    .requestMatchers(HttpMethod.PATCH, "/v1/sites/*")
                    .hasRole("admin")
                    .requestMatchers(HttpMethod.DELETE, "/v1/sites/*", "/v1/regions/*")
                    .hasRole("admin")
                    .requestMatchers(HttpMethod.GET, "/v1/**")
                    .hasAuthority("SCOPE_sites:read")
                    .anyRequest()
                    .denyAll())
        .oauth2ResourceServer(
            o -> o.jwt(j -> j.decoder(decoder).jwtAuthenticationConverter(converter)));
    return http.build();
  }

  @Bean
  JwtDecoder jwtDecoder(
      @Value("${app.security.jwk-set-uri}") String jwkSetUri,
      @Value("${app.security.issuer}") String issuer) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
    return decoder;
  }

  @Bean
  ClaimsAuthorities claimsAuthorities(@Value("${app.security.scope-prefix:}") String scopePrefix) {
    return new ClaimsAuthorities(scopePrefix);
  }

  /** CORS for the local web dev server; in AWS the UI and APIs share one CloudFront origin. */
  @Bean
  CorsConfigurationSource corsConfigurationSource(
      @Value("${app.cors.allowed-origins:}") List<String> origins) {
    CorsConfiguration cors = new CorsConfiguration();
    cors.setAllowedOrigins(origins);
    cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "If-Match", "Idempotency-Key"));
    cors.setExposedHeaders(List.of("ETag", "Location"));
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/v1/**", cors);
    return source;
  }
}
