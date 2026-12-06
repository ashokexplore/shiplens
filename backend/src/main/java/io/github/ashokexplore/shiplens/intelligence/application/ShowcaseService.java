package io.github.ashokexplore.shiplens.intelligence.application;

import io.github.ashokexplore.shiplens.analytics.domain.EffortCategory;
import io.github.ashokexplore.shiplens.intelligence.domain.ChangeTitle;
import io.github.ashokexplore.shiplens.intelligence.domain.DeploymentStory;
import io.github.ashokexplore.shiplens.intelligence.domain.ValueTheme;
import io.github.ashokexplore.shiplens.intelligence.persistence.ShowcaseStore;
import io.github.ashokexplore.shiplens.intelligence.persistence.ShowcaseStore.AreaTouch;
import io.github.ashokexplore.shiplens.intelligence.persistence.ShowcaseStore.Change;
import io.github.ashokexplore.shiplens.intelligence.persistence.ShowcaseStore.ReleaseTag;
import io.github.ashokexplore.shiplens.intelligence.persistence.ShowcaseStore.RepositoryFacts;
import io.github.ashokexplore.shiplens.intelligence.persistence.ShowcaseStore.Scope;
import io.github.ashokexplore.shiplens.intelligence.persistence.ShowcaseStore.Stats;
import io.github.ashokexplore.shiplens.intelligence.persistence.ShowcaseStore.Tag;
import io.github.ashokexplore.shiplens.intelligence.persistence.ShowcaseStore.Work;
import io.github.ashokexplore.shiplens.portfolio.application.ApplicationService;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryRegistrationService;
import io.github.ashokexplore.shiplens.portfolio.domain.Application;
import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.shared.domain.AnalysisWindow;
import io.github.ashokexplore.shiplens.shared.error.ResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The delivery showcase: every deployment an application made in a period, what each one changed
 * and what it is for, and the share of effort each business theme received.
 *
 * <p>A deployment is a change merged into the main branch (a merge, a squash merge or a commit made
 * directly on the branch), not the commits made on the way to it. Deterministic: a change takes
 * the theme most of its commits were classified as, and the shares are shares of merged changes.
 *
 * <p>A release owns the changes merged after the previous release tag of its repository, up to
 * and including its own tag time.
 */
@Service
public class ShowcaseService {

    private static final int MAX_RELEASES = 12;
    private static final int HIGHLIGHTS = 4;
    private static final int MAX_DEPLOYMENTS = 50;
    private static final int MAX_AREAS = 4;

    /** @param percentage share of the categorized changes merged in the same period or release */
    public record ThemeShare(ValueTheme key, String title, String benefit, long changes, BigDecimal percentage,
            List<String> highlights) {
    }

    public record Totals(long releases, long changes, long contributors, long linesChanged) {
    }

    public record ReleaseView(String tagName, long repositoryId, String repositoryName, Instant releasedAt,
            long changes, long contributors, long linesChanged, List<ThemeShare> themes, List<String> highlights) {
    }

    /**
     * The changes of one business theme in a deployment.
     *
     * @param changes every change of the theme, each once
     * @param benefit how these changes help the business, written from them
     * @param total   how many changes the theme has, including any the list leaves out
     */
    public record ChangeGroup(ValueTheme key, String title, List<String> changes, String benefit, int total) {
    }

    /**
     * One change merged into the main branch.
     *
     * @param tags        tags placed on the deployment itself
     * @param release     the release tag this deployment first shipped under; null when no release
     *                    was tagged after it
     * @param title       named after its changes when its own name only says which branch was merged
     * @param groups      what it changed and why, by theme, main theme first; see {@link DeploymentStory}
     * @param areas       the parts of the application it touched, most files first
     */
    public record DeploymentView(long id, String title, Instant deployedAt, long repositoryId,
            String repositoryName, List<String> tags, String release, List<ChangeGroup> groups, List<String> areas) {
    }

    public record RepositoryView(long id, String name, String branchName, Instant lastScannedAt, long changes,
            long contributors, long releases, Instant firstCommitAt) {
    }

    /** @param repositoryId null when the showcase covers every repository of the application */
    public record ShowcaseView(String appCode, String name, String businessArea, Long repositoryId,
            AnalysisWindow window, Totals totals, List<DeploymentView> deployments, List<ThemeShare> themes,
            List<ReleaseView> releases, List<RepositoryView> repositories) {
    }

    private final ApplicationService applications;
    private final RepositoryRegistrationService repositories;
    private final ShowcaseStore store;

    public ShowcaseService(ApplicationService applications, RepositoryRegistrationService repositories,
            ShowcaseStore store) {
        this.applications = applications;
        this.repositories = repositories;
        this.store = store;
    }

    @Transactional(readOnly = true)
    public ShowcaseView showcase(String appCode, Long repositoryId, AnalysisWindow window) {
        Application application = applications.get(appCode);
        // Removed repositories keep their history but take no part in the showcase.
        List<CodeRepository> all = repositories.listForApplication(appCode).stream()
                .filter(CodeRepository::isActive).toList();
        Map<Long, CodeRepository> byId = all.stream().collect(Collectors.toMap(CodeRepository::getId, Function.identity()));
        if (repositoryId != null && !byId.containsKey(repositoryId)) {
            throw new ResourceNotFoundException("Repository not found for this application.");
        }
        long applicationId = application.getId();
        // Commit times are whole seconds, so this is exactly the window [start, end).
        Instant from = window.startInstant().minus(1, ChronoUnit.MICROS);
        Instant to = window.endExclusiveInstant().minus(1, ChronoUnit.MICROS);
        Scope period = new Scope(applicationId, repositoryId, from, to);

        List<ReleaseView> releases = new ArrayList<>();
        Map<Long, Instant> previousTag = new HashMap<>();
        long releasesInWindow = 0;
        List<ReleaseTag> releaseTags = store.releaseTags(applicationId, repositoryId);
        for (ReleaseTag tag : releaseTags) {
            Instant previous = previousTag.put(tag.repositoryId(), tag.releasedAt());
            if (tag.releasedAt().isAfter(from) && !tag.releasedAt().isAfter(to)) {
                releasesInWindow++;
                releases.add(release(applicationId, byId.get(tag.repositoryId()), tag, previous));
            }
        }
        releases.sort(Comparator.comparing(ReleaseView::releasedAt).reversed().thenComparing(ReleaseView::tagName));

        Stats stats = store.stats(period);
        Map<Long, RepositoryFacts> facts = store.repositoryFacts(applicationId).stream()
                .collect(Collectors.toMap(RepositoryFacts::repositoryId, Function.identity()));
        List<RepositoryView> repositoryViews = all.stream()
                .filter(repository -> repositoryId == null || repositoryId.equals(repository.getId()))
                .map(repository -> {
                    RepositoryFacts fact = facts.get(repository.getId());
                    return new RepositoryView(repository.getId(), repository.getName(), repository.getBranchName(),
                            repository.getLastScannedAt(), fact == null ? 0 : fact.changes(),
                            fact == null ? 0 : fact.contributors(), fact == null ? 0 : fact.releases(),
                            fact == null ? null : fact.firstCommitAt());
                }).toList();

        List<Change> changes = store.changes(period); // newest first
        List<DeploymentView> deploymentViews =
                deployments(applicationId, changes.stream().limit(MAX_DEPLOYMENTS).toList(), releaseTags, byId);
        return new ShowcaseView(application.getAppCode(), application.getName(), application.getBusinessArea(),
                repositoryId, window,
                new Totals(releasesInWindow, stats.changes(), stats.contributors(), stats.linesChanged()),
                deploymentViews,
                periodThemes(changes, deploymentViews),
                releases.size() > MAX_RELEASES ? List.copyOf(releases.subList(0, MAX_RELEASES)) : releases,
                repositoryViews);
    }

    private ReleaseView release(long applicationId, CodeRepository repository, ReleaseTag tag, Instant previous) {
        Scope scope = new Scope(applicationId, tag.repositoryId(), previous, tag.releasedAt());
        Stats stats = store.stats(scope);
        List<Change> changes = store.changes(scope); // newest first
        // Up to two changes from each headline theme, most valuable theme first.
        Map<ValueTheme, Integer> taken = new EnumMap<>(ValueTheme.class);
        List<String> highlights = changes.stream()
                .filter(change -> change.category() != null && theme(change.category()).headline())
                .sorted(Comparator.comparing((Change change) -> theme(change.category())))
                .filter(change -> taken.merge(theme(change.category()), 1, Integer::sum) <= 2)
                .map(ShowcaseService::title).distinct().limit(HIGHLIGHTS).toList();
        return new ReleaseView(tag.name(), tag.repositoryId(), repository.getName(), tag.releasedAt(),
                stats.changes(), stats.contributors(), stats.linesChanged(), themes(changes, false), highlights);
    }

    /** The details of each deployment, in the order given. */
    private List<DeploymentView> deployments(long applicationId, List<Change> changes, List<ReleaseTag> releaseTags,
            Map<Long, CodeRepository> repositories) {
        List<Long> ids = changes.stream().map(Change::id).toList();
        Map<Long, List<Work>> work = store.work(ids).stream().collect(Collectors.groupingBy(Work::changeId));
        Map<Long, List<AreaTouch>> areas = store.areas(ids).stream()
                .collect(Collectors.groupingBy(AreaTouch::changeId));
        Map<String, List<String>> tags = store.tags(applicationId).stream().collect(Collectors.groupingBy(
                tag -> tag.repositoryId() + ":" + tag.sha(), Collectors.mapping(Tag::name, Collectors.toList())));

        return changes.stream().map(change -> {
            List<Work> commits = work.getOrDefault(change.id(), List.of());
            List<AreaTouch> touched = areas.getOrDefault(change.id(), List.of());
            DeploymentStory.Story story = DeploymentStory.of(title(change), change.message(), change.merge(),
                    change.category() == null ? null : theme(change.category()),
                    commits.stream().map(commit -> new DeploymentStory.Change(commit.subject(),
                            commit.category() == null ? null : theme(commit.category()))).toList());
            String release = releaseTags.stream()
                    .filter(tag -> tag.repositoryId() == change.repositoryId()
                            && !tag.releasedAt().isBefore(change.mergedAt()))
                    .min(Comparator.comparing(ReleaseTag::releasedAt).thenComparing(ReleaseTag::name))
                    .map(ReleaseTag::name).orElse(null);
            return new DeploymentView(change.id(), story.title(), change.mergedAt(), change.repositoryId(),
                    repositories.get(change.repositoryId()).getName(),
                    tags.getOrDefault(change.repositoryId() + ":" + change.sha(), List.of()), release,
                    story.groups().stream().map(group -> new ChangeGroup(group.theme(), group.theme().title(),
                            group.changes(), group.benefit(), group.total())).toList(),
                    touched.stream().map(AreaTouch::area).filter(area -> area != null).limit(MAX_AREAS).toList());
        }).toList();
    }

    /**
     * The period's share of deployments by theme. A deployment shown in detail counts under the
     * theme most of the changes listed for it fall in, so the shares agree with what the reader
     * sees: repeated pipeline and build commits are one change there, not many. Deployments beyond
     * those shown count under the category most of their commits were classified as.
     *
     * @param changes newest first
     * @param shown   the details of the first changes, in the same order
     */
    private static List<ThemeShare> periodThemes(List<Change> changes, List<DeploymentView> shown) {
        Map<ValueTheme, Long> counts = new EnumMap<>(ValueTheme.class);
        Map<ValueTheme, List<String>> highlights = new EnumMap<>(ValueTheme.class);
        for (int i = 0; i < changes.size(); i++) {
            Change change = changes.get(i);
            ValueTheme theme;
            String title;
            if (i < shown.size()) {
                DeploymentView view = shown.get(i);
                // Groups come main theme first; on equal size the earlier one stands.
                theme = view.groups().stream().reduce((a, b) -> b.total() > a.total() ? b : a)
                        .map(ChangeGroup::key).orElse(null);
                title = view.title();
            } else {
                theme = change.category() == null ? null : theme(change.category());
                title = title(change);
            }
            if (theme == null) {
                continue;
            }
            counts.merge(theme, 1L, Long::sum);
            if (theme.headline()) {
                List<String> list = highlights.computeIfAbsent(theme, key -> new ArrayList<>());
                if (list.size() < HIGHLIGHTS && !list.contains(title)) {
                    list.add(title);
                }
            }
        }
        return shares(counts, highlights);
    }

    /**
     * Themes with at least one categorized change, largest first.
     *
     * @param changes newest first
     */
    private static List<ThemeShare> themes(List<Change> changes, boolean withHighlights) {
        Map<ValueTheme, Long> counts = new EnumMap<>(ValueTheme.class);
        Map<ValueTheme, List<String>> highlights = new EnumMap<>(ValueTheme.class);
        for (Change change : changes) {
            if (change.category() == null) {
                continue;
            }
            ValueTheme theme = theme(change.category());
            counts.merge(theme, 1L, Long::sum);
            if (withHighlights && theme.headline()) {
                List<String> list = highlights.computeIfAbsent(theme, key -> new ArrayList<>());
                String title = title(change);
                if (list.size() < HIGHLIGHTS && !list.contains(title)) {
                    list.add(title);
                }
            }
        }
        return shares(counts, highlights);
    }

    private static List<ThemeShare> shares(Map<ValueTheme, Long> counts, Map<ValueTheme, List<String>> highlights) {
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        return counts.entrySet().stream()
                .sorted(Map.Entry.<ValueTheme, Long>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(entry -> new ThemeShare(entry.getKey(), entry.getKey().title(), entry.getKey().benefit(),
                        entry.getValue(),
                        BigDecimal.valueOf(entry.getValue() * 100).divide(BigDecimal.valueOf(total), 1,
                                RoundingMode.HALF_UP),
                        highlights.getOrDefault(entry.getKey(), List.of())))
                .toList();
    }

    private static String title(Change change) {
        return ChangeTitle.of(change.subject(), change.message(), change.merge());
    }

    private static ValueTheme theme(String category) {
        return ValueTheme.of(EffortCategory.valueOf(category));
    }
}
