package io.github.ashokexplore.shiplens.shared.error;

/** The request conflicts with current state (duplicate, scan already running). Mapped to HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
