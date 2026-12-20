package com.neonescape.controller;

import com.neonescape.dto.LoginRequest;
import com.neonescape.dto.PlayerResponse;
import com.neonescape.dto.RegisterRequest;
import com.neonescape.security.JwtService;
import com.neonescape.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Account endpoints. On register/login the JWT is returned only as an
 * HttpOnly {@code Set-Cookie} header - never in the JSON body - so
 * frontend JavaScript can neither read nor leak it.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;

    public AuthController(AuthService authService, JwtService jwtService) {
        this.authService = authService;
        this.jwtService = jwtService;
    }

    /** Creates an account and logs the new player in. HTTP 201. */
    @PostMapping("/register")
    public ResponseEntity<PlayerResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthService.AuthResult result = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, jwtService.buildAuthCookieHeader(result.token()))
                .body(result.player());
    }

    /** Logs an existing player in. HTTP 200, or 401 for bad credentials. */
    @PostMapping("/login")
    public ResponseEntity<PlayerResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthService.AuthResult result = authService.login(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, jwtService.buildAuthCookieHeader(result.token()))
                .body(result.player());
    }

    /** Returns the currently logged-in player (from the JWT cookie). */
    @GetMapping("/me")
    public PlayerResponse me(Authentication authentication) {
        return PlayerResponse.from(authService.requirePlayer(authentication.getName()));
    }

    /**
     * Logs out by expiring the auth cookie. (A JWT cannot be revoked
     * server-side without a blocklist; the cookie is gone from the
     * browser, and the token itself expires on its own. See README.)
     */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, jwtService.buildLogoutCookieHeader())
                .build();
    }
}
