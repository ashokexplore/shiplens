package io.github.ashokexplore.shiplens.scanning.domain;

import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** An immutable fact read from Git history. Derived data (such as the category) lives elsewhere. */
@Entity
@Table(name = "git_commit")
@Getter
@Setter
@NoArgsConstructor
public class GitCommit extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private CodeRepository repository;

    /** The scan that first recorded this commit. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "scan_id", nullable = false)
    private RepositoryScan scan;

    @Column(nullable = false, length = 40)
    private String sha;

    /** First line of the commit message, truncated to 500 characters. */
    @Column(nullable = false, length = 500)
    private String subject;

    private String message;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private Contributor author;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "committer_id", nullable = false)
    private Contributor committer;

    @Column(nullable = false)
    private Instant authoredAt;

    @Column(nullable = false)
    private Instant committedAt;

    @Column(nullable = false)
    private int parentCount;

    @Column(nullable = false)
    private boolean mergeCommit;

    @Column(nullable = false)
    private int filesChanged;

    @Column(nullable = false)
    private int linesAdded;

    @Column(nullable = false)
    private int linesDeleted;
}
