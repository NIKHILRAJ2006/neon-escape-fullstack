package com.neonescape.controller;

import com.neonescape.dto.HealthResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;

/**
 * Simple public health check: {@code GET /api/health}.
 *
 * <p>Returns HTTP 200 with {@code {"status":"UP", ...}} when the
 * application is running and can query its database. If the database
 * cannot be reached it returns HTTP 503 with {@code "status":"DOWN"}
 * (and {@code "database":"DOWN"}) instead of pretending everything is
 * fine - load balancers and uptime monitors can rely on the status
 * code alone. No connection details or error internals are exposed.
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final DataSource dataSource;

    public HealthController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping
    public ResponseEntity<HealthResponse> health() {
        boolean databaseUp = isDatabaseReachable();
        HealthResponse body = new HealthResponse(
                databaseUp ? "UP" : "DOWN",
                "neon-escape-backend",
                databaseUp ? "UP" : "DOWN",
                Instant.now());
        return ResponseEntity
                .status(databaseUp ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(body);
    }

    private boolean isDatabaseReachable() {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(2);
            statement.execute("SELECT 1");
            return true;
        } catch (Exception ex) {
            return false;
        }
    }
}
