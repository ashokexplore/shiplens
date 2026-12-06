package io.github.ashokexplore.shiplens;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ashokexplore.shiplens.analytics.domain.EffortCategory;
import io.github.ashokexplore.shiplens.analytics.domain.RuleConfiguration;
import io.github.ashokexplore.shiplens.analytics.persistence.RuleConfigurationJpaRepository;
import io.github.ashokexplore.shiplens.portfolio.domain.Application;
import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.scanning.domain.ChangeType;
import io.github.ashokexplore.shiplens.scanning.domain.CommitFile;
import io.github.ashokexplore.shiplens.scanning.domain.Contributor;
import io.github.ashokexplore.shiplens.scanning.domain.GitCommit;
import io.github.ashokexplore.shiplens.scanning.domain.RepositoryScan;
import io.github.ashokexplore.shiplens.scanning.domain.ScanType;
import io.github.ashokexplore.shiplens.shared.domain.AnalysisWindow;
import io.github.ashokexplore.shiplens.shared.domain.WindowType;
import io.github.ashokexplore.shiplens.support.IntegrationTestBase;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Round-trips the Phase 1 model through a real PostgreSQL (see IntegrationTestBase).
 */
@Transactional
class DomainModelPersistenceTest extends IntegrationTestBase {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private RuleConfigurationJpaRepository rules;

    @Test
    void defaultRulesAreSeededForEveryCategory() {
        List<RuleConfiguration> seeded = rules.findByEnabledTrueOrderByPriorityAsc();

        assertThat(seeded).extracting(RuleConfiguration::getCategory)
                .containsExactlyInAnyOrder(EffortCategory.SECURITY, EffortCategory.BUG_FIX,
                        EffortCategory.PERFORMANCE, EffortCategory.TESTING, EffortCategory.DOCUMENTATION,
                        EffortCategory.INFRASTRUCTURE, EffortCategory.TECHNICAL_DEBT,
                        EffortCategory.REFACTORING, EffortCategory.FEATURE);
        assertThat(seeded.get(0).getKeywords()).contains("cve");
        assertThat(seeded).allMatch(RuleConfiguration::isSystemDefault);
    }

    @Test
    void scannedFactsAndDerivedResultsRoundTrip() {
        Application app = new Application("mdt", "Member Data Transition", "Enrollment");
        entityManager.persist(app);
        CodeRepository repo = new CodeRepository(app, "mdt-transform", "C:\\Repos\\mdt-transform", "main");
        entityManager.persist(repo);
        RepositoryScan scan = new RepositoryScan(repo, ScanType.FULL, "tester", Instant.now());
        entityManager.persist(scan);
        Contributor author = new Contributor("Dev.One@Example.com", "Dev One");
        entityManager.persist(author);

        GitCommit commit = new GitCommit();
        commit.setRepository(repo);
        commit.setScan(scan);
        commit.setSha("a".repeat(40));
        commit.setSubject("Implement order intake");
        commit.setAuthor(author);
        commit.setCommitter(author);
        commit.setAuthoredAt(Instant.now());
        commit.setCommittedAt(Instant.now());
        commit.setParentCount(1);
        entityManager.persist(commit);

        CommitFile file = new CommitFile();
        file.setCommit(commit);
        file.setRepository(repo);
        file.setFilePath("src/main/java/orders/Intake.java");
        file.setDirectoryPath("src/main/java/orders");
        file.setChangeType(ChangeType.ADDED);
        file.setLinesAdded(120);
        file.setCommittedAt(commit.getCommittedAt());
        entityManager.persist(file);

        entityManager.flush();
        entityManager.clear();

        Application reloadedApp = entityManager.find(Application.class, app.getId());
        assertThat(reloadedApp.getAppCode()).isEqualTo("MDT");
        assertThat(reloadedApp.getCreatedAt()).isNotNull();
        assertThat(reloadedApp.getCreatedBy()).isNotBlank();
        assertThat(entityManager.find(Contributor.class, author.getId()).getEmail())
                .isEqualTo("dev.one@example.com");

        assertThat(entityManager.find(CommitFile.class, file.getId()).getCommit().getSha())
                .isEqualTo(commit.getSha());
    }
}
