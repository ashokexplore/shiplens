package io.github.ashokexplore.shiplens.analytics.persistence;

import io.github.ashokexplore.shiplens.analytics.domain.Hotspot;
import io.github.ashokexplore.shiplens.shared.domain.WindowType;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HotspotJpaRepository extends JpaRepository<Hotspot, Long> {

    @Modifying(flushAutomatically = true)
    @Query("delete from Hotspot h where h.repository.id = :repositoryId and h.window.type = :type "
            + "and h.window.end = :end")
    int deleteSnapshot(@Param("repositoryId") Long repositoryId, @Param("type") WindowType type,
            @Param("end") LocalDate end);
}
