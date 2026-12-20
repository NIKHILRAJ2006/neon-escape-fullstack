package com.neonescape.dto;

import java.time.Instant;
import java.util.Map;

/** Consistent JSON shape for every API error. */
public record ErrorResponse(int status, String error, String message,
                            Map<String, String> fieldErrors, Instant timestamp) {

    public static ErrorResponse of(int status, String error, String message) {
        return new ErrorResponse(status, error, message, Map.of(), Instant.now());
    }

    public static ErrorResponse of(int status, String error, String message,
                                   Map<String, String> fieldErrors) {
        return new ErrorResponse(status, error, message, fieldErrors, Instant.now());
    }
}
