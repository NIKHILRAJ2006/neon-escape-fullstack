package com.neonescape.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for {@code POST /api/scores}.
 *
 * <p>The bounds are sanity caps, not proof of honest play: the game runs
 * in the browser, so a determined user can always forge a request. The
 * caps simply reject impossible values (negative scores, level 99,
 * millions of crystals). See "Known limitations" in the README.
 *
 * <p>Cap rationale: a full five-sector Hard-mode run scores well under
 * 100,000 points and the whole game contains roughly 60 crystals, so
 * 200,000 points / 200 crystals leaves generous headroom while still
 * blocking absurd submissions.
 */
public record SubmitScoreRequest(

        @NotNull(message = "Score is required")
        @Min(value = 0, message = "Score cannot be negative")
        @Max(value = 200_000, message = "Score exceeds the maximum plausible value")
        Integer score,

        @NotNull(message = "Highest level completed is required")
        @Min(value = 1, message = "Highest level completed must be between 1 and 5")
        @Max(value = 5, message = "Highest level completed must be between 1 and 5")
        Integer highestLevelCompleted,

        @NotNull(message = "Crystals collected is required")
        @Min(value = 0, message = "Crystals collected cannot be negative")
        @Max(value = 200, message = "Crystals collected exceeds the maximum plausible value")
        Integer crystalsCollected
) {
}
