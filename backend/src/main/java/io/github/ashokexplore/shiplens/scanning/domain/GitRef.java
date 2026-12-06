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

/** A branch or tag found in a repository. Tags flagged releaseTag feed release intelligence. */
@Entity
@Table(name = "git_ref")
@Getter
@Setter
@NoArgsConstructor
public class GitRef extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private CodeRepository repository;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RefType refType;

    @Column(nullable = false, length = 500)
    private String name;

    @Column(nullable = false, length = 40)
    private String targetSha;

    @Column(nullable = false)
    private boolean releaseTag;

    private Instant taggedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "last_seen_scan_id")
    private RepositoryScan lastSeenScan;
}
