package io.github.ashokexplore.shiplens.scanning.application;

/** A scan cannot continue. The message is written for the user and stored on the scan. */
public class ScanFailedException extends RuntimeException {

    public ScanFailedException(String userMessage) {
        super(userMessage);
    }

    public ScanFailedException(String userMessage, Throwable cause) {
        super(userMessage, cause);
    }
}
