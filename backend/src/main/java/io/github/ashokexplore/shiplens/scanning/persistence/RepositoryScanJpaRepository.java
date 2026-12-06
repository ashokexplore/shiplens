package io.github.ashokexplore.shiplens.scanning.persistence;

import io.github.ashokexplore.shiplens.scanning.domain.RepositoryScan;
import io.github.ashokexplore.shiplens.scanning.domain.ScanStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepositoryScanJpaRepository extends JpaRepository<RepositoryScan, Long> {

    List<RepositoryScan> findByRepositoryIdOrderByRequestedAtDesc(Long repositoryId);

    Page<RepositoryScan> findByRepositoryId(Long repositoryId, Pageable pageable);

    boolean existsByRepositoryIdAndStatusIn(Long repositoryId, Collection<ScanStatus> statuses);

    List<RepositoryScan> findByStatusIn(Collection<ScanStatus> statuses);

    /** Progress counters, updated per batch so a running scan can be watched. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RepositoryScan s set s.commitsScanned = s.commitsScanned + :commits, "
            + "s.filesScanned = s.filesScanned + :files where s.id = :id")
    void addProgress(@Param("id") Long id, @Param("commits") int commits, @Param("files") int files);
}
