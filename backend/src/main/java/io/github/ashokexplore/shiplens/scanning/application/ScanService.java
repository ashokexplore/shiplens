package io.github.ashokexplore.shiplens.scanning.application;

import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.portfolio.persistence.CodeRepositoryJpaRepository;
import io.github.ashokexplore.shiplens.scanning.domain.RepositoryScan;
import io.github.ashokexplore.shiplens.scanning.domain.ScanType;
import io.github.ashokexplore.shiplens.scanning.persistence.RepositoryScanJpaRepository;
import io.github.ashokexplore.shiplens.shared.audit.AuditTrail;
import io.github.ashokexplore.shiplens.shared.error.ConflictException;
import io.github.ashokexplore.shiplens.shared.error.ResourceNotFoundException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.Executor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Use cases for requesting scans and reading scan history. */
@Service
public class ScanService {

    private static final String ALREADY_RUNNING = "A scan is already queued or running for this repository.";

    private final RepositoryScanJpaRepository scans;
    private final CodeRepositoryJpaRepository repositories;
    private final AuditTrail auditTrail;
    private final ScanRunner runner;
    private final GitCredentials credentials;
    private final Executor scanExecutor;
    private final TransactionTemplate transaction;

    public ScanService(RepositoryScanJpaRepository scans, CodeRepositoryJpaRepository repositories,
            AuditTrail auditTrail, ScanRunner runner, GitCredentials credentials,
            @Qualifier("scanExecutor") Executor scanExecutor, PlatformTransactionManager transactionManager) {
        this.scans = scans;
        this.repositories = repositories;
        this.auditTrail = auditTrail;
        this.runner = runner;
        this.credentials = credentials;
        this.scanExecutor = scanExecutor;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Records the request and hands it to the background executor. The scan row is committed
     * before the executor is told about it, so the worker always finds it.
     *
     * <p>A repository fetched by its link uses the sign-in of the person asking, taken from their
     * session now, because the scan runs later on another thread where there is no session.
     */
    public RepositoryScan requestScan(long repositoryId, ScanType scanType) {
        RepositoryScan scan;
        try {
            scan = transaction.execute(status -> createScan(repositoryId, scanType));
        } catch (DataIntegrityViolationException e) {
            // Two simultaneous requests: the database's one-active-scan index rejected this one.
            throw new ConflictException(ALREADY_RUNNING);
        }
        long scanId = scan.getId();
        String token = credentials.tokenForLink(scan.getRepository().getRemoteUrl()).orElse(null);
        scanExecutor.execute(() -> runner.run(scanId, token));
        return scan;
    }

    private RepositoryScan createScan(long repositoryId, ScanType scanType) {
        CodeRepository repository = repositories.findById(repositoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Repository not found."));
        if (!repository.isActive()) {
            throw new ConflictException("The repository is inactive and cannot be scanned.");
        }
        if (scans.existsByRepositoryIdAndStatusIn(repositoryId, ScanPersistence.ACTIVE)) {
            throw new ConflictException(ALREADY_RUNNING);
        }
        RepositoryScan scan = scans.saveAndFlush(
                new RepositoryScan(repository, scanType, auditTrail.currentActor(), Instant.now()));
        auditTrail.record("SCAN_REQUESTED", ScanPersistence.ENTITY_TYPE, scan.getId(),
                Map.of("repositoryId", repositoryId, "scanType", scanType.name()));
        return scan;
    }

    @Transactional(readOnly = true)
    public RepositoryScan get(long scanId) {
        return scans.findById(scanId).orElseThrow(() -> new ResourceNotFoundException("Scan not found."));
    }

    @Transactional(readOnly = true)
    public Page<RepositoryScan> history(long repositoryId, Pageable pageable) {
        if (!repositories.existsById(repositoryId)) {
            throw new ResourceNotFoundException("Repository not found.");
        }
        return scans.findByRepositoryId(repositoryId, pageable);
    }
}
