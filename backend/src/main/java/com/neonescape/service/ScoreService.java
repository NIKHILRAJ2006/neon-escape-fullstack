package com.neonescape.service;

import com.neonescape.dto.BestScoreResponse;
import com.neonescape.dto.LeaderboardEntryResponse;
import com.neonescape.dto.PageResponse;
import com.neonescape.dto.ScoreResponse;
import com.neonescape.dto.SubmitScoreRequest;
import com.neonescape.entity.GameScore;
import com.neonescape.entity.Player;
import com.neonescape.repository.GameScoreRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Score submission, history, best score and the global leaderboard.
 *
 * <p>Trust note: scores are produced by the browser game, so the server
 * cannot prove a score was earned honestly. Validation therefore checks
 * plausibility only (see {@link SubmitScoreRequest} for the caps). The
 * player a score belongs to always comes from the authenticated JWT,
 * never from the request body.
 */
@Service
public class ScoreService {

    private final GameScoreRepository gameScoreRepository;
    private final AuthService authService;

    public ScoreService(GameScoreRepository gameScoreRepository, AuthService authService) {
        this.gameScoreRepository = gameScoreRepository;
        this.authService = authService;
    }

    @Transactional
    public ScoreResponse submitScore(String username, SubmitScoreRequest request) {
        Player player = authService.requirePlayer(username);
        GameScore saved = gameScoreRepository.save(new GameScore(
                player, request.score(), request.highestLevelCompleted(),
                request.crystalsCollected()));
        return ScoreResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<ScoreResponse> myScores(String username) {
        Player player = authService.requirePlayer(username);
        return gameScoreRepository.findByPlayerOrderByCompletedAtDesc(player).stream()
                .map(ScoreResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public BestScoreResponse myBest(String username) {
        Player player = authService.requirePlayer(username);
        return gameScoreRepository
                .findFirstByPlayerOrderByScoreDescCompletedAtAsc(player)
                .map(BestScoreResponse::from)
                .orElseGet(BestScoreResponse::empty);
    }

    /**
     * Global leaderboard: one row per player with their best score and
     * highest level completed.
     *
     * <p>Ordering is deterministic: best score descending, then whoever
     * achieved that score earliest, then username A-Z. Pagination is
     * applied after sorting; ranks continue across pages.
     */
    @Transactional(readOnly = true)
    public PageResponse<LeaderboardEntryResponse> leaderboard(int page, int size) {
        Map<Long, Instant> achievedAt = gameScoreRepository.findBestScoreAchievedAt().stream()
                .collect(Collectors.toMap(
                        row -> (Long) row[0],
                        row -> (Instant) row[1]));

        List<GameScoreRepository.LeaderboardAggregate> sorted =
                gameScoreRepository.findLeaderboardAggregates().stream()
                        .map(row -> new GameScoreRepository.LeaderboardAggregate(
                                (Long) row[0],
                                (String) row[1],
                                ((Number) row[2]).intValue(),
                                ((Number) row[3]).intValue(),
                                achievedAt.get((Long) row[0])))
                        .sorted(Comparator
                                .comparingInt(GameScoreRepository.LeaderboardAggregate::bestScore)
                                .reversed()
                                .thenComparing(GameScoreRepository.LeaderboardAggregate::bestScoreAchievedAt,
                                        Comparator.nullsLast(Comparator.naturalOrder()))
                                .thenComparing(GameScoreRepository.LeaderboardAggregate::username))
                        .toList();

        int total = sorted.size();
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        int from = Math.min(page * size, total);
        int to = Math.min(from + size, total);

        List<LeaderboardEntryResponse> content = new java.util.ArrayList<>();
        for (int i = from; i < to; i++) {
            var aggregate = sorted.get(i);
            content.add(new LeaderboardEntryResponse(
                    i + 1, aggregate.username(), aggregate.bestScore(),
                    aggregate.highestLevelCompleted()));
        }
        return new PageResponse<>(content, page, size, total, totalPages);
    }
}
