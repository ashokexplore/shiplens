package io.github.ashokexplore.shiplens.scanning.domain;

/** Lifecycle of a repository scan. */
public enum ScanStatus {
    QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED
}
