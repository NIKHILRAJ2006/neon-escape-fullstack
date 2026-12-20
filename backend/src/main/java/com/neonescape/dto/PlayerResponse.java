package com.neonescape.dto;

import com.neonescape.entity.Player;

import java.time.Instant;

/**
 * Public view of a player account. Deliberately contains no password
 * hash. Email is only ever returned to the account owner themselves
 * (register / login / {@code GET /api/auth/me}), never on the leaderboard.
 */
public record PlayerResponse(Long id, String username, String email, Instant createdAt) {

    public static PlayerResponse from(Player player) {
        return new PlayerResponse(player.getId(), player.getUsername(),
                player.getEmail(), player.getCreatedAt());
    }
}
