package io.github.ashokexplore.shiplens.scanning.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Scans run in the background, one at a time: ShipLens is a single-machine application, and
 * serial scans keep disk and database load predictable. Further requests wait in the queue.
 */
@Configuration
public class ScanExecutionConfig {

    private static final Logger LOG = LoggerFactory.getLogger(ScanExecutionConfig.class);

    private final ScanPersistence persistence;

    public ScanExecutionConfig(ScanPersistence persistence) {
        this.persistence = persistence;
    }

    @Bean
    public ThreadPoolTaskExecutor scanExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(1000);
        executor.setThreadNamePrefix("scan-");
        return executor;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void closeOutInterruptedScans() {
        int count = persistence.failInterrupted();
        if (count > 0) {
            LOG.warn("Marked {} scan(s) interrupted by the previous shutdown as failed", count);
        }
    }
}
