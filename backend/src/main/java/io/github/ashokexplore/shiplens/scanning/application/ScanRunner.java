package io.github.ashokexplore.shiplens.scanning.application;

import io.github.ashokexplore.shiplens.portfolio.application.RemoteRepositoryPolicy;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryPathValidator;
import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.CommitData;
import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.GitHistory;
import io.github.ashokexplore.shiplens.scanning.application.ScanPersistence.BatchResult;
import io.github.ashokexplore.shiplens.scanning.application.ScanPersistence.ScanJob;
import io.github.ashokexplore.shiplens.scanning.domain.ScanType;
import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/**
 * Executes one scan from start to finish (FR2). Never throws: every outcome, including an
 * unexpected error, ends as a COMPLETED or FAILED scan row with a reason the user can read.
 *
 * <p>Full scan: stored history is deleted and rebuilt from the branch head. Incremental scan:
 * only commits reachable from the head but not from the last scanned commit are read. An
 * incremental scan with no baseline (first scan, or after a path/branch change) runs as a full
 * scan. If the baseline is no longer part of the branch (history rewritten), the scan fails
 * and asks for a full rescan rather than silently mixing two histories.
 */
@Component
public class ScanRunner {

    private static final Logger LOG = LoggerFactory.getLogger(ScanRunner.class);

    private final GitHistoryReader historyReader;
    private final RepositoryPathValidator pathValidator;
    private final RemoteRepositoryPolicy remotePolicy;
    private final RemoteHistory remoteHistory;
    private final ScanPersistence persistence;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final int batchSize;
    private final Pattern releaseTagPattern;

    public ScanRunner(GitHistoryReader historyReader, RepositoryPathValidator pathValidator,
            RemoteRepositoryPolicy remotePolicy, RemoteHistory remoteHistory,
            ScanPersistence persistence, ScanProperties properties,
            org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
        this.remotePolicy = remotePolicy;
        this.remoteHistory = remoteHistory;
        this.historyReader = historyReader;
        this.pathValidator = pathValidator;
        this.persistence = persistence;
        this.batchSize = properties.batchSize();
        this.releaseTagPattern = Pattern.compile(properties.releaseTagPattern());
    }

    /** Runs a scan of a folder, or of a link without a sign-in. */
    public void run(long scanId) {
        run(scanId, null);
    }

    /**
     * @param token the sign-in of the person who asked for the scan, for the link's host; null
     *              when they gave none. It is used for this scan only and never stored.
     */
    public void run(long scanId, String token) {
        MDC.put("scanId", String.valueOf(scanId));
        long startedNanos = System.nanoTime();
        try {
            ScanJob job = persistence.start(scanId);
            LOG.info("Scan started: repositoryId={} type={}", job.repositoryId(), job.scanType());
            int[] totals = scan(job, token);
            LOG.info("Scan completed: repositoryId={} commits={} files={} durationMs={}",
                    job.repositoryId(), totals[0], totals[1], (System.nanoTime() - startedNanos) / 1_000_000);
            publishCompleted(job);
        } catch (ScanFailedException | InvalidRequestException e) {
            LOG.warn("Scan failed: {}", e.getMessage(), e.getCause());
            markFailed(scanId, e.getMessage());
        } catch (RuntimeException e) {
            LOG.error("Scan failed unexpectedly", e);
            markFailed(scanId, "The scan failed unexpectedly. See the application log for scan " + scanId + ".");
        } finally {
            MDC.remove("scanId");
        }
    }

    private int[] scan(ScanJob job, String token) {
        // Re-validated on every scan: the folder may have moved or changed since registration.
        Path path = job.remoteUrl() == null ? pathValidator.validate(job.localPath()) : fetch(job, token);
        int[] totals = new int[2];
        try (GitHistory history = historyReader.open(path)) {
            String head = history.resolveBranchHead(job.branchName());
            String baseline = job.baselineSha();
            boolean full = job.scanType() == ScanType.FULL || baseline == null;
            if (!full && !history.isAncestor(baseline, head)) {
                throw new ScanFailedException("The last scanned commit is no longer part of branch '"
                        + job.branchName() + "' (its history was rewritten). Run a full rescan.");
            }
            if (full) {
                persistence.clearHistory(job.repositoryId());
                baseline = null;
            }
            boolean placeAll = full || persistence.hasCommitsWithoutLanding(job.repositoryId());

            Map<String, Long> contributorIds = new HashMap<>();
            List<CommitData> batch = new ArrayList<>(batchSize);
            history.forEachCommit(head, baseline, commit -> {
                batch.add(commit);
                if (batch.size() >= batchSize) {
                    store(job, batch, contributorIds, totals);
                }
            });
            store(job, batch, contributorIds, totals);

            // Place every commit under the change that merged it into the branch. History stored
            // before this was recorded is placed in full the first time it is scanned again.
            history.forEachMainlineMerge(head, placeAll ? null : baseline,
                    merge -> persistence.landUnder(job.repositoryId(), merge));
            persistence.landRemainingOnMainline(job.repositoryId());

            persistence.replaceRefs(job, history.refs(), releaseTagPattern);
            persistence.complete(job, head, baseline);
        }
        return totals;
    }

    /**
     * Brings a repository registered by its link up to date before it is read. The link is
     * checked against the allowed hosts again, because the list may have changed since it was
     * registered, and the token is only ever the one given for that host.
     */
    private Path fetch(ScanJob job, String token) {
        RemoteRepositoryPolicy.Remote remote = remotePolicy.check(job.remoteUrl());
        Path folder = remotePolicy.copyFolder(job.localPath());
        LOG.info("Fetching history: repositoryId={} host={}", job.repositoryId(), remote.host());
        remoteHistory.fetch(folder, remote.url(), remote.host(), token);
        return folder;
    }

    private void store(ScanJob job, List<CommitData> batch, Map<String, Long> contributorIds, int[] totals) {
        if (batch.isEmpty()) {
            return;
        }
        BatchResult result = persistence.saveBatch(job, batch, contributorIds);
        totals[0] += result.commits();
        totals[1] += result.files();
        batch.clear();
    }

    /** Derived data is rebuilt by listeners; their failure must not turn a good scan into a failed one. */
    private void publishCompleted(ScanJob job) {
        try {
            events.publishEvent(new ScanCompletedEvent(job.scanId(), job.repositoryId()));
        } catch (RuntimeException e) {
            LOG.error("Post-scan processing failed for repositoryId={}", job.repositoryId(), e);
        }
    }

    private void markFailed(long scanId, String reason) {
        try {
            persistence.fail(scanId, reason);
        } catch (RuntimeException e) {
            LOG.error("Could not record scan failure", e);
        }
    }
}
