package io.github.ashokexplore.shiplens.scanning.persistence;

import io.github.ashokexplore.shiplens.scanning.domain.GitRef;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GitRefJpaRepository extends JpaRepository<GitRef, Long> {

    java.util.List<GitRef> findByRepositoryId(Long repositoryId);
}
