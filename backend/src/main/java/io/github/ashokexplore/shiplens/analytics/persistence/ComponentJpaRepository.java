package io.github.ashokexplore.shiplens.analytics.persistence;

import io.github.ashokexplore.shiplens.analytics.domain.Component;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ComponentJpaRepository extends JpaRepository<Component, Long> {

    List<Component> findByRepositoryId(Long repositoryId);

    @EntityGraph(attributePaths = "repository")
    List<Component> findByRepositoryIdOrderByPathAsc(Long repositoryId);

    boolean existsByRepositoryIdAndPath(Long repositoryId, String path);
}
