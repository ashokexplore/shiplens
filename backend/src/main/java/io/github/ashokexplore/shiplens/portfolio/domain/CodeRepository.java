package io.github.ashokexplore.shiplens.portfolio.domain;

import io.github.ashokexplore.shiplens.shared.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A Git repository (local clone + tracked branch) registered under an application. Named
 * CodeRepository to avoid confusion with Spring Data "repositories".
 */
@Entity
@Table(name = "repository")
@Getter
@Setter
@NoArgsConstructor
public class CodeRepository extends AuditableEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @NotBlank
    @Size(max = 200)
    @Column(nullable = false, length = 200)
    private String name;

    @NotBlank
    @Size(max = 1000)
    @Column(nullable = false, length = 1000)
    private String localPath;

    @Size(max = 1000)
    @Column(length = 1000)
    private String remoteUrl;

    @NotBlank
    @Size(max = 255)
    @Column(nullable = false)
    private String branchName = "main";

    @Column(nullable = false)
    private boolean active = true;

    /**
     * Whether the repository is fetched from {@link #remoteUrl} rather than read from a folder
     * the user cloned. {@link #localPath} is then the folder ShipLens keeps the fetched history in.
     */
    @Column(nullable = false)
    private boolean remote;

    /** Head commit reached by the last successful scan; the starting point for incremental scans. */
    @Column(length = 40)
    private String lastScannedCommitSha;

    private Instant lastScannedAt;

    public CodeRepository(Application application, String name, String localPath, String branchName) {
        this.application = application;
        this.name = name;
        this.localPath = localPath;
        this.branchName = branchName;
    }
}
