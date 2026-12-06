package io.github.ashokexplore.shiplens.analytics.domain;

import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.shared.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A named area of an application ("Order Processing Module") mapped to a folder path prefix.
 * Auto-detected from folder structure and renamable by users so reports use business names.
 */
@Entity
@Table(name = "component")
@Getter
@Setter
@NoArgsConstructor
public class Component extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private CodeRepository repository;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Component parent;

    @Column(nullable = false, length = 200)
    private String name;

    /** Folder path prefix relative to the repository root, '/'-separated. */
    @Column(nullable = false, length = 1000)
    private String path;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ComponentType componentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ComponentSource source;

    @Column(nullable = false)
    private boolean active = true;
}
