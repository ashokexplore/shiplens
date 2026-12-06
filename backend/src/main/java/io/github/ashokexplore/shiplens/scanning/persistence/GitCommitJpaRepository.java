package io.github.ashokexplore.shiplens.scanning.persistence;

import io.github.ashokexplore.shiplens.scanning.domain.GitCommit;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GitCommitJpaRepository extends JpaRepository<GitCommit, Long> {

    boolean existsByRepositoryIdAndSha(Long repositoryId, String sha);

    long countByRepositoryId(Long repositoryId);

    @Query("select c.sha from GitCommit c where c.repository.id = :repositoryId and c.sha in :shas")
    List<String> findExistingShas(@Param("repositoryId") Long repositoryId,
            @Param("shas") Collection<String> shas);

    @Query(value = "select exists(select 1 from git_commit where repository_id = :repositoryId "
            + "and landed_by_id is null)", nativeQuery = true)
    boolean hasCommitsWithoutLanding(@Param("repositoryId") Long repositoryId);

    /** Records the mainline merge that brought these commits onto the scanned branch. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update git_commit set landed_by_id = (select m.id from git_commit m "
            + "where m.repository_id = :repositoryId and m.sha = :mergeSha) "
            + "where repository_id = :repositoryId and sha in (:shas)", nativeQuery = true)
    int landUnder(@Param("repositoryId") Long repositoryId, @Param("mergeSha") String mergeSha,
            @Param("shas") Collection<String> shas);

    /** Every commit no merge brought in sits on the branch's own line: it is its own change. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update git_commit set landed_by_id = id where repository_id = :repositoryId "
            + "and landed_by_id is null", nativeQuery = true)
    int landRemainingOnMainline(@Param("repositoryId") Long repositoryId);

    /** Full rescan: the database cascades the delete to commit_file and engineering_effort. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from GitCommit c where c.repository.id = :repositoryId")
    int deleteByRepositoryId(@Param("repositoryId") Long repositoryId);
}
