package io.github.ashokexplore.shiplens.portfolio.persistence;

import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CodeRepositoryJpaRepository extends JpaRepository<CodeRepository, Long> {

    List<CodeRepository> findByApplicationId(Long applicationId);

    @EntityGraph(attributePaths = "application")
    List<CodeRepository> findByApplicationIdOrderByNameAsc(Long applicationId);

    @EntityGraph(attributePaths = "application")
    Optional<CodeRepository> findWithApplicationById(Long id);

    Optional<CodeRepository> findByApplicationIdAndLocalPathAndBranchName(Long applicationId,
            String localPath, String branchName);

    Optional<CodeRepository> findByApplicationIdAndRemoteTrueAndRemoteUrlAndBranchName(Long applicationId,
            String remoteUrl, String branchName);

    /**
     * Records the scan baseline without going through the entity, so a background scan neither
     * bumps the optimistic-lock version under a user editing the repository nor rewrites the
     * "updated by" audit columns.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update CodeRepository r set r.lastScannedCommitSha = :sha, r.lastScannedAt = :at where r.id = :id")
    void recordScanBaseline(@Param("id") Long id, @Param("sha") String sha, @Param("at") Instant at);

    /** Forgets the baseline, so the next scan of the repository starts from scratch. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update CodeRepository r set r.lastScannedCommitSha = null where r.id = :id")
    void clearScanBaseline(@Param("id") Long id);
}
