package com.neonescape.controller;

import com.neonescape.dto.BestScoreResponse;
import com.neonescape.dto.ScoreResponse;
import com.neonescape.dto.SubmitScoreRequest;
import com.neonescape.service.ScoreService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Score endpoints. All of them require a logged-in player; the player is
 * identified by the JWT cookie, never by anything in the request.
 */
@RestController
@RequestMapping("/api/scores")
public class ScoreController {

    private final ScoreService scoreService;

    public ScoreController(ScoreService scoreService) {
        this.scoreService = scoreService;
    }

    /** Submits a finished game's result. HTTP 201. */
    @PostMapping
    public ResponseEntity<ScoreResponse> submitScore(Authentication authentication,
                                                     @Valid @RequestBody SubmitScoreRequest request) {
        ScoreResponse saved = scoreService.submitScore(authentication.getName(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    /** The logged-in player's score history, newest first. */
    @GetMapping("/my")
    public List<ScoreResponse> myScores(Authentication authentication) {
        return scoreService.myScores(authentication.getName());
    }

    /** The logged-in player's best score (zeroes if none submitted yet). */
    @GetMapping("/my/best")
    public BestScoreResponse myBest(Authentication authentication) {
        return scoreService.myBest(authentication.getName());
    }
}
