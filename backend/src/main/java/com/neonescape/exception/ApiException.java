package com.neonescape.exception;

import org.springframework.http.HttpStatus;

/**
 * An expected, user-facing API error (duplicate username, bad login, ...).
 * The {@link GlobalExceptionHandler} turns it into a clean JSON response
 * with the given HTTP status.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
