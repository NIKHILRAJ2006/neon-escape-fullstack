package com.neonescape.repository;

import com.neonescape.entity.GameScore;
import com.neonescape.entity.Player;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface GameScoreRepository extends JpaRepository<GameScore, Long> {

    /** A player's score history, newest first. */
    List<GameScore> findByPlayerOrderByCompletedAtDesc(Player player);

    /** A player's single best result (earliest one wins ties). */
    Optional<GameScore> findFirstByPlayerOrderByScoreDescCompletedAtAsc(Player player);

    /**
     * Per-player leaderboard aggregates: best score and highest level.
     * Returned as [playerId, username, bestScore, highestLevel].
     * Sorting/pagination is done in the service so the tie-breaking
     * rule stays easy to read and test.
     */
    @Query("""
            SELECT gs.player.id, gs.player.username, MAX(gs.score), MAX(gs.highestLevelCompleted)
            FROM GameScore gs
            GROUP BY gs.player.id, gs.player.username
            """)
    List<Object[]> findLeaderboardAggregates();

    /**
     * For each player, when they first achieved their best score.
     * Used as the leaderboard tie-breaker: whoever reached the tied
     * score first ranks higher.
     * Returned as [playerId, bestScoreAchievedAt].
     */
    @Query("""
            SELECT gs.player.id, MIN(gs.completedAt)
            FROM GameScore gs
            WHERE gs.score = (SELECT MAX(other.score) FROM GameScore other WHERE other.player = gs.player)
            GROUP BY gs.player.id
            """)
    List<Object[]> findBestScoreAchievedAt();

    /** Helper type so the service does not juggle raw arrays everywhere. */
    record LeaderboardAggregate(Long playerId, String username, int bestScore,
                                int highestLevelCompleted, Instant bestScoreAchievedAt) {
    }
}
