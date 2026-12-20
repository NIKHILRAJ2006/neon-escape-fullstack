package com.neonescape.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * One submitted game result, always linked to the authenticated player
 * who earned it (the player is taken from the JWT, never from the
 * request body, so nobody can submit scores as someone else).
 */
@Entity
@Table(name = "game_scores")
public class GameScore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @Column(nullable = false)
    private int score;

    /** Highest sector (level 1-5) the player had completed for this result. */
    @Column(nullable = false)
    private int highestLevelCompleted;

    @Column(nullable = false)
    private int crystalsCollected;

    /** When the result was submitted / the game was completed. */
    @Column(nullable = false)
    private Instant completedAt;

    protected GameScore() {
        // Required by JPA.
    }

    public GameScore(Player player, int score, int highestLevelCompleted, int crystalsCollected) {
        this.player = player;
        this.score = score;
        this.highestLevelCompleted = highestLevelCompleted;
        this.crystalsCollected = crystalsCollected;
        this.completedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Player getPlayer() {
        return player;
    }

    public int getScore() {
        return score;
    }

    public int getHighestLevelCompleted() {
        return highestLevelCompleted;
    }

    public int getCrystalsCollected() {
        return crystalsCollected;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
