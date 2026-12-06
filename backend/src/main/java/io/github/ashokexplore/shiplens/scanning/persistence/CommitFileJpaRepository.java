package io.github.ashokexplore.shiplens.scanning.persistence;

import io.github.ashokexplore.shiplens.scanning.domain.CommitFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CommitFileJpaRepository extends JpaRepository<CommitFile, Long> {

    java.util.List<CommitFile> findByCommitId(Long commitId);
}
