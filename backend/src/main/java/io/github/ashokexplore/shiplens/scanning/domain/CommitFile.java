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

/**
 * One file touched by one commit. Highest-volume table: repository, committedAt and
 * directoryPath are denormalised so hotspot roll-ups do not join back to the commit.
 */
@Entity
@Table(name = "commit_file")
@Getter
@Setter
@NoArgsConstructor
public class CommitFile extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "commit_id", nullable = false)
    private GitCommit commit;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private CodeRepository repository;

    @Column(nullable = false)
    private String filePath;

    /** Parent folder of filePath, '/'-separated; empty string for files at the repository root. */
    @Column(nullable = false)
    private String directoryPath;

    /** Path before a rename or copy; null otherwise. */
    private String previousPath;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChangeType changeType;

    @Column(nullable = false)
    private int linesAdded;

    @Column(nullable = false)
    private int linesDeleted;

    @Column(nullable = false)
    private boolean binaryFile;

    @Column(nullable = false)
    private Instant committedAt;
}
