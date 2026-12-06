package io.github.ashokexplore.shiplens.analytics.domain;

import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.scanning.domain.GitCommit;
import io.github.ashokexplore.shiplens.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The effort category assigned to one commit, with the rule and keyword that decided it so
 * every classification is explainable. Re-created when rules change.
 */
@Entity
@Table(name = "engineering_effort")
@Getter
@Setter
@NoArgsConstructor
public class EngineeringEffort extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "commit_id", nullable = false, unique = true)
    private GitCommit commit;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private CodeRepository repository;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EffortCategory category;

    /** Null when no rule matched (category UNCATEGORIZED) or the rule was later deleted. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rule_id")
    private RuleConfiguration rule;

    @Column(length = 200)
    private String matchedKeyword;

    @Column(nullable = false)
    private Instant classifiedAt;
}
