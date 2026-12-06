package io.github.ashokexplore.shiplens.analytics.application;

import io.github.ashokexplore.shiplens.analytics.domain.CommitClassifier;
import io.github.ashokexplore.shiplens.analytics.domain.CommitClassifier.Classification;
import io.github.ashokexplore.shiplens.analytics.persistence.EffortStore;
import io.github.ashokexplore.shiplens.analytics.persistence.EffortStore.PendingCommit;
import io.github.ashokexplore.shiplens.analytics.persistence.RuleConfigurationJpaRepository;
import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.portfolio.persistence.CodeRepositoryJpaRepository;
import io.github.ashokexplore.shiplens.shared.audit.AuditTrail;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Applies the rule engine to scanned commits. Merge commits are not classified: they
 * integrate work that is already classified on the commits being merged.
 */
@Service
public class ClassificationService {

    private static final Logger LOG = LoggerFactory.getLogger(ClassificationService.class);
    private static final int BATCH_SIZE = 1000;

    private final RuleConfigurationJpaRepository rules;
    private final CodeRepositoryJpaRepository repositories;
    private final EffortStore efforts;
    private final AuditTrail auditTrail;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public ClassificationService(RuleConfigurationJpaRepository rules, CodeRepositoryJpaRepository repositories,
            EffortStore efforts, AuditTrail auditTrail, Clock clock, PlatformTransactionManager transactionManager) {
        this.rules = rules;
        this.repositories = repositories;
        this.efforts = efforts;
        this.auditTrail = auditTrail;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Classifies commits that have no category yet (new commits after a scan). */
    public int classifyNew(long repositoryId) {
        CommitClassifier classifier = new CommitClassifier(rules.findByEnabledTrueOrderByPriorityAsc());
        int total = 0;
        long afterId = 0;
        while (true) {
            long cursor = afterId;
            List<PendingCommit> page = transaction.execute(status -> {
                List<PendingCommit> pending = efforts.findUnclassified(repositoryId, cursor, BATCH_SIZE);
                if (!pending.isEmpty()) {
                    efforts.insert(repositoryId, classify(classifier, pending), clock.instant());
                }
                return pending;
            });
            if (page == null || page.isEmpty()) {
                break;
            }
            total += page.size();
            afterId = page.get(page.size() - 1).id();
        }
        LOG.info("Classified commits: repositoryId={} count={}", repositoryId, total);
        return total;
    }

    /** Discards and rebuilds every classification of a repository with the current rules. */
    public int reclassify(long repositoryId) {
        transaction.executeWithoutResult(status -> efforts.deleteForRepository(repositoryId));
        return classifyNew(repositoryId);
    }

    /** Rebuilds classifications for every repository; run after rules change. */
    public ReclassificationResult reclassifyAll() {
        int commits = 0;
        List<CodeRepository> all = repositories.findAll();
        for (CodeRepository repository : all) {
            commits += reclassify(repository.getId());
        }
        int repositoryCount = all.size();
        int commitCount = commits;
        transaction.executeWithoutResult(status -> auditTrail.record("COMMITS_RECLASSIFIED", "RuleConfiguration",
                null, Map.of("repositories", repositoryCount, "commits", commitCount)));
        return new ReclassificationResult(repositoryCount, commitCount);
    }

    public record ReclassificationResult(int repositories, int commitsClassified) {
    }

    private Map<Long, Classification> classify(CommitClassifier classifier, List<PendingCommit> commits) {
        Map<Long, List<String>> paths = classifier.usesFilePaths()
                ? efforts.findFilePaths(commits.stream().map(PendingCommit::id).toList())
                : Map.of();
        Map<Long, Classification> result = new LinkedHashMap<>();
        for (PendingCommit commit : commits) {
            result.put(commit.id(), classifier.classify(commit.subject(), commit.message(),
                    paths.getOrDefault(commit.id(), List.of())));
        }
        return result;
    }
}
