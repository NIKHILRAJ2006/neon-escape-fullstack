package com.neonescape.controller;

import com.neonescape.dto.LeaderboardEntryResponse;
import com.neonescape.dto.PageResponse;
import com.neonescape.exception.ApiException;
import com.neonescape.service.ScoreService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public global leaderboard. Defaults to the top 10 players;
 * {@code ?page=1&size=10} pages through the rest (page is 0-based).
 */
@RestController
@RequestMapping("/api/leaderboard")
public class LeaderboardController {

    private final ScoreService scoreService;

    public LeaderboardController(ScoreService scoreService) {
        this.scoreService = scoreService;
    }

    @GetMapping
    public PageResponse<LeaderboardEntryResponse> leaderboard(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        if (page < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Page cannot be negative.");
        }
        if (size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Size must be between 1 and 100.");
        }
        return scoreService.leaderboard(page, size);
    }
}
