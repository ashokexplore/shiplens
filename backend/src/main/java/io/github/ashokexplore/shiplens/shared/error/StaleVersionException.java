package io.github.ashokexplore.shiplens.shared.error;

/** The caller edited an out-of-date copy (optimistic locking). Mapped to HTTP 412. */
public class StaleVersionException extends RuntimeException {

    public StaleVersionException(String message) {
        super(message);
    }
}
