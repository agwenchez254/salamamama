package app.hms.auth.internal;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless resource server (short-lived HS256 JWT in dev; point {@code spring.security.oauth2.resourceserver.jwt.issuer-uri}
 * at an OIDC provider and drop the local issuer in production). OWASP API Top 10: deny-by-default, method security,
 * no cookies/CSRF surface, strict CORS, hardened headers.
 */
@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(SecurityProperties.class)
class SecurityConfig {

    // @Bean
    // SecurityFilterChain api(HttpSecurity http) throws Exception {
    //     http.csrf(AbstractHttpConfigurer::disable)   // bearer-token API, no ambient credentials
    //         .cors(Customizer.withDefaults())
    //         .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
    //         .headers(h -> h
    //             .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000))
    //             .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
    //             .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
    //             .frameOptions(f -> f.deny()))
    //         .authorizeHttpRequests(a -> a
    //             .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/refresh").permitAll()
    //             .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
    //             .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
    //             .anyRequest().authenticated())
    //         .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtConverter())));
    //     return http.build();
    // }

    @Bean
@Order(1)
@Profile({"local", "dev"})
SecurityFilterChain swaggerUi(HttpSecurity http) throws Exception {
    http
        .securityMatcher("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**")
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(a -> a.anyRequest().permitAll())
        .headers(h -> h
            .contentSecurityPolicy(csp -> csp.policyDirectives(
                "default-src 'self'; " +
                "img-src 'self' data:; " +
                "style-src 'self' 'unsafe-inline'; " +
                "script-src 'self' 'unsafe-inline'; " +
                "connect-src 'self'; " +
                "frame-ancestors 'none'"
            ))
            .frameOptions(f -> f.deny()));
    return http.build();
}

@Bean
@Order(2)
SecurityFilterChain api(HttpSecurity http) throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)   // bearer-token API, no ambient credentials
        .cors(Customizer.withDefaults())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .headers(h -> h
            .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000))
            .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
            .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
            .frameOptions(f -> f.deny()))
        .authorizeHttpRequests(a -> a
            .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout").permitAll()
            .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
            .anyRequest().authenticated())
        .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtConverter())));
    return http.build();
}

    private JwtAuthenticationConverter jwtConverter() {
        var c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(jwt -> {
            List<String> roles = jwt.getClaimAsStringList("roles");
            Collection<GrantedAuthority> out = new java.util.ArrayList<>();
            if (roles != null) roles.forEach(r -> out.add(new SimpleGrantedAuthority("ROLE_" + r)));
            return out;
        });
        return c;
    }

    // @Bean
    // CorsConfigurationSource cors(SecurityProperties props) {
    //     var cfg = new CorsConfiguration();
    //     cfg.setAllowedOriginPatterns(List.of("http://localhost:*"));          // exact origins or patterns such as http://localhost:*
    //     cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    //     cfg.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "X-Request-Id", "If-Match"));
    //     cfg.setExposedHeaders(List.of("ETag", "Location"));
    //     cfg.setMaxAge(1800L);
    //     var src = new UrlBasedCorsConfigurationSource();
    //     src.registerCorsConfiguration("/api/**", cfg);
    //     return src;
    // }

    @Bean
    CorsConfigurationSource corsConfigurationSource(SecurityProperties props) {
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOriginPatterns(List.of("http://localhost:4200", "http://localhost:*")); // dev only
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("*"));
        cfg.setExposedHeaders(List.of("Authorization"));
        cfg.setAllowCredentials(true);
        cfg.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cfg);
        return source;
    }

    /** The one value that is public (it ships in application-dev.yml). It must never sign tokens outside dev, test or local runs. */
    static final String KNOWN_DEV_SECRET = "dev-only-secret-change-me-dev-only-secret-change-me";

    /** Fails startup rather than ever signing tokens with a missing, short or publicly known key. */
    static SecretKey key(SecurityProperties p, Environment env) {
        String secret = p.jwtSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("hms.security.jwt-secret is not set. Provide HMS_JWT_SECRET (at least 32 random bytes).");
        }
        byte[] k = secret.getBytes(StandardCharsets.UTF_8);
        if (k.length < 32) throw new IllegalStateException("hms.security.jwt-secret must be at least 32 bytes");
        if (KNOWN_DEV_SECRET.equals(secret) && !env.acceptsProfiles(Profiles.of("dev", "test", "local"))) {
            throw new IllegalStateException("hms.security.jwt-secret is the public development value. Set HMS_JWT_SECRET to a private key outside dev and test.");
        }
        return new SecretKeySpec(k, "HmacSHA256");
    }

    @Bean JwtEncoder jwtEncoder(SecurityProperties p, Environment env) { return new NimbusJwtEncoder(new ImmutableSecret<>(key(p, env))); }

    @Bean JwtDecoder jwtDecoder(SecurityProperties p, Environment env) {
        return NimbusJwtDecoder.withSecretKey(key(p, env)).macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(10); }
}
