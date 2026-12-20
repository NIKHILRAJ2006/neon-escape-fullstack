package com.neonescape.config;

import com.neonescape.dto.ErrorResponse;
import com.neonescape.security.CsrfCookieFilter;
import com.neonescape.security.JwtAuthenticationFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Spring Security setup.
 *
 * <p>Authentication is stateless: the JWT lives in an HttpOnly cookie
 * (see {@code JwtService}) and {@link JwtAuthenticationFilter} validates
 * it on every request. There is no server-side session.
 *
 * <p>CSRF is <b>enabled</b>, because cookie authentication needs it:
 * Spring issues an {@code XSRF-TOKEN} cookie and the frontend must echo
 * it in the {@code X-XSRF-TOKEN} header for every POST. Combined with
 * the auth cookie's SameSite=Lax attribute this gives two layers of
 * CSRF protection. (CSRF tokens are not secret from the site's own
 * JavaScript - that is the point of the double-submit pattern - which is
 * why the XSRF cookie is readable while the JWT cookie is HttpOnly.)
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final AppProperties properties;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final CsrfCookieFilter csrfCookieFilter;
    private final ObjectMapper objectMapper;

    public SecurityConfig(AppProperties properties,
                          JwtAuthenticationFilter jwtAuthenticationFilter,
                          CsrfCookieFilter csrfCookieFilter,
                          ObjectMapper objectMapper) {
        this.properties = properties;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.csrfCookieFilter = csrfCookieFilter;
        this.objectMapper = objectMapper;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        // Plain (non-XOR) handler so the header value equals the cookie
        // value - the standard setup for a JavaScript frontend.
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
        csrfHandler.setCsrfRequestAttributeName(null);

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(csrfHandler))
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Public account endpoints
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                        // Public leaderboard and health check
                        .requestMatchers(HttpMethod.GET, "/api/leaderboard", "/api/health").permitAll()
                        // Known player-only endpoints need a logged-in player.
                        // They are listed explicitly (instead of "/api/**") so
                        // that an unknown /api/... route falls through to a
                        // proper 404 response rather than a misleading 401.
                        .requestMatchers("/api/auth/me", "/api/auth/logout", "/api/scores/**")
                        .authenticated()
                        .requestMatchers("/api/**").permitAll()
                        // The static game frontend (index.html, css, js)
                        .anyRequest().permitAll())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, ex) ->
                                writeError(response, HttpStatus.UNAUTHORIZED,
                                        "You must be logged in to do that."))
                        .accessDeniedHandler((request, response, ex) ->
                                writeError(response, HttpStatus.FORBIDDEN,
                                        "Request blocked: missing or invalid CSRF token.")))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(csrfCookieFilter, CsrfFilter.class);

        return http.build();
    }

    /**
     * CORS for when the frontend is served from a different origin than
     * the API (e.g. a static dev server on port 5500). Credentials are
     * allowed so the auth cookie flows; origins are an explicit allowlist
     * from configuration (CORS_ALLOWED_ORIGINS), never "*".
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(properties.getCors().getAllowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Content-Type", "X-XSRF-TOKEN"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String message)
            throws java.io.IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(),
                ErrorResponse.of(status.value(), status.getReasonPhrase(), message));
    }
}
