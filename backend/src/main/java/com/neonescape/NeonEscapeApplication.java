package com.neonescape;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * NEON ESCAPE backend entry point.
 *
 * <p>The original game is a static HTML/CSS/JavaScript/Canvas frontend
 * (see the {@code frontend/} folder). This Spring Boot application adds
 * player accounts, score storage and a global leaderboard on top of it
 * without changing the game itself.
 */
@SpringBootApplication
public class NeonEscapeApplication {

    public static void main(String[] args) {
        SpringApplication.run(NeonEscapeApplication.class, args);
    }
}
