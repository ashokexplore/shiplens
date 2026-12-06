package io.github.ashokexplore.shiplens.portfolio.persistence;

import io.github.ashokexplore.shiplens.portfolio.domain.Application;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApplicationJpaRepository extends JpaRepository<Application, Long> {

    Optional<Application> findByAppCodeIgnoreCase(String appCode);

    Page<Application> findByAppCodeContainingIgnoreCaseOrNameContainingIgnoreCase(String appCode,
            String name, Pageable pageable);
}
