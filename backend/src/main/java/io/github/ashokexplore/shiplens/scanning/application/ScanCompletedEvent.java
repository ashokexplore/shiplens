package io.github.ashokexplore.shiplens.scanning.application;

/**
 * Published after a scan has been committed as COMPLETED. Later contexts (analytics,
 * intelligence) listen for it; scanning itself knows nothing about them.
 */
public record ScanCompletedEvent(long scanId, long repositoryId) {
}
