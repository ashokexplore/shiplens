package io.github.ashokexplore.shiplens.scanning.persistence;

import io.github.ashokexplore.shiplens.scanning.domain.Contributor;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContributorJpaRepository extends JpaRepository<Contributor, Long> {

    java.util.Optional<Contributor> findByEmail(String email);
}
