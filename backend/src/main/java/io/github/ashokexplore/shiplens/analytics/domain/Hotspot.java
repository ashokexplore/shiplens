package io.github.ashokexplore.shiplens.analytics.domain;

import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.scanning.domain.RepositoryScan;
import io.github.ashokexplore.shiplens.shared.domain.AnalysisWindow;
import io.github.ashokexplore.shiplens.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A ranked engineering attention zone for a repository and analysis window (FR5). */
@Entity
@Table(name = "hotspot")
@Getter
@Setter
@NoArgsConstructor
public class Hotspot extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private CodeRepository repository;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "scan_id")
    private RepositoryScan scan;

    @Embedded
    private AnalysisWindow window;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private HotspotTargetType targetType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private HotspotType hotspotType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "component_id")
    private Component component;

    @Column(nullable = false)
    private String targetPath;

    @Column(nullable = false)
    private int modificationCount;

    @Column(nullable = false)
    private int distinctContributors;

    @Column(nullable = false)
    private int linesAdded;

    @Column(nullable = false)
    private int linesDeleted;

    @Column(nullable = false)
    private int reworkCount;

    @Column(nullable = false, precision = 7, scale = 2)
    private BigDecimal score = BigDecimal.ZERO;

    @Column(nullable = false)
    private int rankPosition;

    @Column(nullable = false)
    private Instant generatedAt;
}
