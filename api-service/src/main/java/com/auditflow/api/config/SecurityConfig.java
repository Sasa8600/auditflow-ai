package com.auditflow.api.config;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;

/**
 * Stateless JWT resource server with three roles (ADR 0015):
 *
 * <ul>
 *   <li>{@code USER}: documents, search, ask, chat, invoices
 *   <li>{@code AUDITOR}: + audit trail, eval results, MCP
 *   <li>{@code ADMIN}: + running evaluations
 * </ul>
 *
 * When {@code auditflow.security.enabled=false} everything is open, as before P8.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

    static final String USER = "USER";
    static final String AUDITOR = "AUDITOR";
    static final String ADMIN = "ADMIN";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AuthProperties auth) throws Exception {
        http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        if (!auth.enabled()) {
            // Open mode: no cookies, sessions or credentials exist, so there is nothing a forged
            // cross-site request could ride on.
            return http.csrf(csrf -> csrf.ignoringRequestMatchers(AnyRequestMatcher.INSTANCE))
                    .authorizeHttpRequests(a -> a.anyRequest().permitAll())
                    .build();
        }
        // CSRF stays on; only requests that carry their own bearer token skip it, because a browser
        // never attaches an Authorization header to a cross-site request by itself.
        http.csrf(csrf -> csrf.ignoringRequestMatchers(SecurityConfig::hasBearerToken));
        return http.authorizeHttpRequests(a -> a.requestMatchers(
                                "/actuator/health/**", "/actuator/info", "/v3/api-docs/**", "/swagger-ui/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/evals/run")
                        .hasRole(ADMIN)
                        .requestMatchers("/api/v1/evals/**", "/api/v1/audit/**", "/mcp/**", "/mcp")
                        .hasAnyRole(AUDITOR, ADMIN)
                        .requestMatchers("/api/**")
                        .hasAnyRole(USER, AUDITOR, ADMIN)
                        .anyRequest()
                        .denyAll())
                .oauth2ResourceServer(o -> o.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter(auth))))
                .httpBasic(b -> b.disable())
                .build();
    }

    static boolean hasBearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        return header != null && header.regionMatches(true, 0, "Bearer ", 0, 7);
    }

    static JwtAuthenticationConverter jwtConverter(AuthProperties auth) {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles(auth.rolesClaim()));
        converter.setPrincipalClaimName("preferred_username");
        return converter;
    }

    /** {@code realm_access.roles: ["user", "auditor"]} → {@code ROLE_USER, ROLE_AUDITOR}. */
    public static Converter<Jwt, Collection<GrantedAuthority>> roles(String path) {
        return jwt -> {
            Object node = jwt.getClaims();
            for (String part : path.split("\\.")) {
                node = node instanceof Map<?, ?> map ? map.get(part) : null;
            }
            if (!(node instanceof List<?> list)) {
                return List.of();
            }
            return list.stream()
                    .map(role -> (GrantedAuthority) new SimpleGrantedAuthority(
                            "ROLE_" + String.valueOf(role).toUpperCase(Locale.ROOT)))
                    .toList();
        };
    }
}
