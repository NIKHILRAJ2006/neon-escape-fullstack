package com.neonescape.security;

import com.neonescape.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.Optional;

/**
 * Creates and verifies JWTs, and builds the HttpOnly cookie that carries
 * them. The token is never exposed to JavaScript: the browser stores it
 * in an HttpOnly cookie and sends it automatically with API requests.
 */
@Service
public class JwtService {

    private final AppProperties properties;
    private final SecretKey signingKey;

    public JwtService(AppProperties properties) {
        this.properties = properties;
        String secret = properties.getJwt().getSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET must be set to a random string of at least 32 characters");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /** Creates a signed JWT whose subject is the player's username. */
    public String createToken(String username) {
        Date now = new Date();
        Date expiry = new Date(now.getTime()
                + Duration.ofMinutes(properties.getJwt().getExpirationMinutes()).toMillis());
        return Jwts.builder()
                .subject(username)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(signingKey)
                .compact();
    }

    /**
     * Returns the username inside the token if the signature is valid and
     * the token has not expired; empty for missing/tampered/expired tokens.
     */
    public Optional<String> extractUsername(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Optional.ofNullable(claims.getSubject());
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public String cookieName() {
        return properties.getJwt().getCookieName();
    }

    /**
     * Set-Cookie header value for a fresh login token:
     * HttpOnly (JavaScript cannot read it), SameSite=Lax (not sent on
     * cross-site POSTs), Path=/, and Secure when configured for HTTPS.
     */
    public String buildAuthCookieHeader(String token) {
        ResponseCookie cookie = ResponseCookie.from(cookieName(), token)
                .httpOnly(true)
                .secure(properties.getCookie().isSecure())
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ofMinutes(properties.getJwt().getExpirationMinutes()))
                .build();
        return cookie.toString();
    }

    /** Set-Cookie header value that immediately expires the auth cookie (logout). */
    public String buildLogoutCookieHeader() {
        ResponseCookie cookie = ResponseCookie.from(cookieName(), "")
                .httpOnly(true)
                .secure(properties.getCookie().isSecure())
                .sameSite("Lax")
                .path("/")
                .maxAge(0)
                .build();
        return cookie.toString();
    }

    public static final String SET_COOKIE = HttpHeaders.SET_COOKIE;
}
