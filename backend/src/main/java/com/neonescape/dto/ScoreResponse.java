package com.neonescape.dto;

import com.neonescape.entity.GameScore;

import java.time.Instant;

/** One stored game result, as returned by the score endpoints. */
public record ScoreResponse(Long id, int score, int highestLevelCompleted,
                            int crystalsCollected, Instant completedAt) {

    public static ScoreResponse from(GameScore gameScore) {
        return new ScoreResponse(gameScore.getId(), gameScore.getScore(),
                gameScore.getHighestLevelCompleted(), gameScore.getCrystalsCollected(),
                gameScore.getCompletedAt());
    }
}
