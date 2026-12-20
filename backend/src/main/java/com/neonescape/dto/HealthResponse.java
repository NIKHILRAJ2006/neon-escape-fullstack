package com.neonescape.dto;

import java.time.Instant;

/**
 * Response for {@code GET /api/health}. Deliberately contains no
 * connection details, credentials or version internals - just whether
 * the application and its database are reachable.
 */
public record HealthResponse(String status, String application, String database, Instant timestamp) {
}
