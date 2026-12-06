package io.github.ashokexplore.shiplens.analytics.persistence;

import io.github.ashokexplore.shiplens.analytics.domain.RuleConfiguration;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RuleConfigurationJpaRepository extends JpaRepository<RuleConfiguration, Long> {

    List<RuleConfiguration> findByEnabledTrueOrderByPriorityAsc();

    List<RuleConfiguration> findAllByOrderByPriorityAscIdAsc();

    Optional<RuleConfiguration> findByNameIgnoreCase(String name);
}
