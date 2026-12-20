package com.neonescape.service;

import com.neonescape.dto.LoginRequest;
import com.neonescape.dto.PlayerResponse;
import com.neonescape.dto.RegisterRequest;
import com.neonescape.entity.Player;
import com.neonescape.exception.ApiException;
import com.neonescape.repository.PlayerRepository;
import com.neonescape.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registration and login business logic.
 *
 * <p>Passwords are hashed with BCrypt before storage and are never
 * logged or returned. Login failures always use the same generic
 * message so attackers cannot tell whether the username exists.
 */
@Service
public class AuthService {

    private final PlayerRepository playerRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(PlayerRepository playerRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this.playerRepository = playerRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /** Result of a successful register/login: the player plus a fresh JWT. */
    public record AuthResult(PlayerResponse player, String token) {
    }

    @Transactional
    public AuthResult register(RegisterRequest request) {
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase();

        if (playerRepository.existsByUsername(username)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "That username is already taken. Please choose another one.");
        }
        if (playerRepository.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "An account with that email already exists. Try logging in instead.");
        }

        Player player = new Player(username, email, passwordEncoder.encode(request.password()));
        playerRepository.save(player);
        return new AuthResult(PlayerResponse.from(player), jwtService.createToken(username));
    }

    @Transactional(readOnly = true)
    public AuthResult login(LoginRequest request) {
        Player player = playerRepository.findByUsername(request.username().trim())
                .filter(p -> passwordEncoder.matches(request.password(), p.getPasswordHash()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "Invalid username or password."));
        return new AuthResult(PlayerResponse.from(player),
                jwtService.createToken(player.getUsername()));
    }

    /** Looks up the currently authenticated player by JWT subject (username). */
    @Transactional(readOnly = true)
    public Player requirePlayer(String username) {
        return playerRepository.findByUsername(username)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "Your session is no longer valid. Please log in again."));
    }
}
