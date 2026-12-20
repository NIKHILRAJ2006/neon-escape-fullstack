package com.neonescape.dto;

import com.neonescape.entity.GameScore;

import java.time.Instant;

/**
 * Response for {@code GET /api/scores/my/best}. When the player has not
 * submitted any score yet this is all zeroes with a null date (HTTP 200),
 * which keeps the frontend simple.
 */
public record BestScoreResponse(int bestScore, int highestLevelCompleted,
                                int crystalsCollected, Instant completedAt) {

    public static BestScoreResponse from(GameScore gameScore) {
        return new BestScoreResponse(gameScore.getScore(),
                gameScore.getHighestLevelCompleted(), gameScore.getCrystalsCollected(),
                gameScore.getCompletedAt());
    }

    public static BestScoreResponse empty() {
        return new BestScoreResponse(0, 0, 0, null);
    }
}
