package io.github.ashokexplore.shiplens.analytics.application;

import io.github.ashokexplore.shiplens.analytics.domain.EffortCategory;
import io.github.ashokexplore.shiplens.analytics.persistence.EffortStore;
import io.github.ashokexplore.shiplens.analytics.persistence.EffortStore.CategoryTotals;
import io.github.ashokexplore.shiplens.analytics.persistence.EffortStore.ClassifiedCommit;
import io.github.ashokexplore.shiplens.portfolio.application.ApplicationService;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryRegistrationService;
import io.github.ashokexplore.shiplens.portfolio.domain.Application;
import io.github.ashokexplore.shiplens.shared.domain.AnalysisWindow;
import io.github.ashokexplore.shiplens.shared.error.ResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Where engineering effort went in a time window (FR3, FR4). */
@Service
@Transactional(readOnly = true)
public class EffortAnalyticsService {

    /** One category's share. Percentage is of classified commits, one decimal place. */
    public record CategoryShare(EffortCategory category, long commits, BigDecimal percentage,
            long linesAdded, long linesDeleted) {
    }

    /**
     * @param classifiedCommits   non-merge commits with a category; the base of the percentages
     * @param unclassifiedCommits non-merge commits with no category yet (classification pending)
     * @param mergeCommits        merge commits in the window; never classified
     * @param categories          every category, largest first, including those with no commits
     */
    public record EffortBreakdown(AnalysisWindow window, long classifiedCommits, long unclassifiedCommits,
            long mergeCommits, List<CategoryShare> categories) {
    }

    /** One classified commit with the evidence for its category. */
    public record CommitEvidence(String sha, long repositoryId, String subject, String authorName,
            java.time.Instant committedAt, EffortCategory category, String ruleName, String matchedKeyword) {
    }

    private final ApplicationService applications;
    private final RepositoryRegistrationService repositories;
    private final EffortStore efforts;

    public EffortAnalyticsService(ApplicationService applications, RepositoryRegistrationService repositories,
            EffortStore efforts) {
        this.applications = applications;
        this.repositories = repositories;
        this.efforts = efforts;
    }

    /** @param repositoryId null for all repositories of the application */
    public EffortBreakdown breakdown(String appCode, Long repositoryId, AnalysisWindow window) {
        Application application = scope(appCode, repositoryId);
        Map<EffortCategory, CategoryTotals> byCategory = new EnumMap<>(EffortCategory.class);
        long unclassified = 0;
        for (CategoryTotals totals : efforts.totalsByCategory(application.getId(), repositoryId,
                window.startInstant(), window.endExclusiveInstant())) {
            if (totals.category() == null) {
                unclassified = totals.commits();
            } else {
                byCategory.put(EffortCategory.valueOf(totals.category()), totals);
            }
        }
        long classified = byCategory.values().stream().mapToLong(CategoryTotals::commits).sum();
        List<CategoryShare> shares = new ArrayList<>();
        for (EffortCategory category : EffortCategory.values()) {
            CategoryTotals totals = byCategory.get(category);
            long commits = totals == null ? 0 : totals.commits();
            shares.add(new CategoryShare(category, commits, percentage(commits, classified),
                    totals == null ? 0 : totals.linesAdded(), totals == null ? 0 : totals.linesDeleted()));
        }
        shares.sort(Comparator.comparingLong(CategoryShare::commits).reversed()
                .thenComparing(CategoryShare::category));
        long merges = efforts.countMergeCommits(application.getId(), repositoryId,
                window.startInstant(), window.endExclusiveInstant());
        return new EffortBreakdown(window, classified, unclassified, merges, shares);
    }

    /** Classified commits with the rule and keyword that decided each one, newest first. */
    public List<CommitEvidence> commits(String appCode, Long repositoryId, EffortCategory category,
            AnalysisWindow window, int page, int size) {
        Application application = scope(appCode, repositoryId);
        int limit = Math.min(Math.max(size, 1), 100);
        return efforts.findClassified(application.getId(), repositoryId, category == null ? null : category.name(),
                window.startInstant(), window.endExclusiveInstant(), limit, (long) Math.max(page, 0) * limit)
                .stream()
                .map((ClassifiedCommit c) -> new CommitEvidence(c.sha(), c.repositoryId(), c.subject(),
                        c.authorName(), c.committedAt(), EffortCategory.valueOf(c.category()), c.ruleName(),
                        c.matchedKeyword()))
                .toList();
    }

    private Application scope(String appCode, Long repositoryId) {
        Application application = applications.get(appCode);
        if (repositoryId != null
                && !repositories.get(repositoryId).getApplication().getId().equals(application.getId())) {
            throw new ResourceNotFoundException("Repository not found for this application.");
        }
        return application;
    }

    private static BigDecimal percentage(long part, long whole) {
        if (whole == 0) {
            return BigDecimal.ZERO.setScale(1);
        }
        return BigDecimal.valueOf(part * 100).divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
    }
}
