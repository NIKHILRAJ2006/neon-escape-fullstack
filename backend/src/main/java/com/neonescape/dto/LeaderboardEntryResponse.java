package com.neonescape.dto;

/**
 * One leaderboard row. Contains only public information - never email
 * addresses or any other private account data.
 */
public record LeaderboardEntryResponse(int rank, String username, int bestScore,
                                       int highestLevelCompleted) {
}
