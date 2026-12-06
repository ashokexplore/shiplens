package io.github.ashokexplore.shiplens.scanning.domain;

import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One execution of the scanner against a repository; the unit of scan history and audit. */
@Entity
@Table(name = "repository_scan")
@Getter
@Setter
@NoArgsConstructor
public class RepositoryScan extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private CodeRepository repository;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ScanType scanType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ScanStatus status = ScanStatus.QUEUED;

    @Column(nullable = false, length = 100)
    private String triggeredBy;

    @Column(nullable = false)
    private Instant requestedAt;

    private Instant startedAt;

    private Instant completedAt;

    /** Exclusive lower bound of an incremental scan; null for a full scan. */
    @Column(length = 40)
    private String baseCommitSha;

    /** Branch head at the time of the scan. */
    @Column(length = 40)
    private String headCommitSha;

    @Column(nullable = false)
    private int commitsScanned;

    @Column(nullable = false)
    private int filesScanned;

    @Column(nullable = false)
    private int branchesFound;

    @Column(nullable = false)
    private int tagsFound;

    private String errorMessage;

    public RepositoryScan(CodeRepository repository, ScanType scanType, String triggeredBy, Instant requestedAt) {
        this.repository = repository;
        this.scanType = scanType;
        this.triggeredBy = triggeredBy;
        this.requestedAt = requestedAt;
    }
}
