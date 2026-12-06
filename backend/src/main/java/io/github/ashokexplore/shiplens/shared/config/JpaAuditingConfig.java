package io.github.ashokexplore.shiplens.shared.config;

import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Populates created/updated audit columns. Phase 1 runs single-user on a local PC, so the
 * auditor is the OS account; this bean is the single seam to swap for an authenticated
 * principal when the application gains sign-in.
 */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {

    @Bean
    public AuditorAware<String> auditorAware() {
        return () -> Optional.of(System.getProperty("user.name", "system"));
    }

    /** Single source of "now" for window calculations, replaceable in tests. */
    @Bean
    public java.time.Clock clock() {
        return java.time.Clock.systemUTC();
    }
}
