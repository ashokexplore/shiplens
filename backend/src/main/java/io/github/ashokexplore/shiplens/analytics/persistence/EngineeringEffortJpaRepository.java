package io.github.ashokexplore.shiplens.analytics.persistence;

import io.github.ashokexplore.shiplens.analytics.domain.EngineeringEffort;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EngineeringEffortJpaRepository extends JpaRepository<EngineeringEffort, Long> {
}
