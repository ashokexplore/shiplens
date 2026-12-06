package io.github.ashokexplore.shiplens.analytics.application;

import io.github.ashokexplore.shiplens.scanning.application.ScanCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Brings derived analytics up to date after every completed scan: classify the new commits,
 * detect components, then snapshot hotspots. Runs on the scan worker thread, so the next
 * queued scan starts only once analytics for this one are consistent.
 */
@Component
public class PostScanAnalytics {

    private static final Logger LOG = LoggerFactory.getLogger(PostScanAnalytics.class);

    private final ClassificationService classification;
    private final ComponentService components;
    private final HotspotService hotspots;

    public PostScanAnalytics(ClassificationService classification, ComponentService components,
            HotspotService hotspots) {
        this.classification = classification;
        this.components = components;
        this.hotspots = hotspots;
    }

    @EventListener
    @org.springframework.core.annotation.Order(100)
    public void onScanCompleted(ScanCompletedEvent event) {
        int classified = classification.classifyNew(event.repositoryId());
        int detected = components.detect(event.repositoryId());
        int stored = hotspots.snapshot(event.repositoryId(), event.scanId());
        LOG.info("Post-scan analytics: repositoryId={} classified={} componentsDetected={} hotspotsStored={}",
                event.repositoryId(), classified, detected, stored);
    }
}
