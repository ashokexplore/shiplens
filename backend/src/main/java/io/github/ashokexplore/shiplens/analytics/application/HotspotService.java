package io.github.ashokexplore.shiplens.analytics.application;

import io.github.ashokexplore.shiplens.analytics.domain.Component;
import io.github.ashokexplore.shiplens.analytics.domain.Hotspot;
import io.github.ashokexplore.shiplens.analytics.domain.HotspotTargetType;
import io.github.ashokexplore.shiplens.analytics.domain.HotspotType;
import io.github.ashokexplore.shiplens.analytics.persistence.HotspotJpaRepository;
import io.github.ashokexplore.shiplens.analytics.persistence.HotspotStore;
import io.github.ashokexplore.shiplens.analytics.persistence.HotspotStore.Activity;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryRegistrationService;
import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.scanning.domain.RepositoryScan;
import io.github.ashokexplore.shiplens.shared.domain.AnalysisWindow;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hotspot detection (FR5): ranks files, folders and components as engineering attention zones.
 *
 * <p>Four deterministic rankings, each with a qualifying threshold so that ordinary activity is
 * not reported as a hotspot:
 * <ul>
 *   <li>MOST_CHANGED — by number of modifications; at least 2</li>
 *   <li>REWORK — by changes made within 14 days of the previous change to the same file; at least 1</li>
 *   <li>VOLATILE — by lines added plus deleted; at least 2 modifications</li>
 *   <li>LONG_TERM — by distinct months with changes; at least 3 months</li>
 * </ul>
 * The score is the ranking figure as a percentage of the highest in the same list (0–100).
 */
@Service
public class HotspotService {

    public static final int REWORK_DAYS = 14;
    static final int SNAPSHOT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;

    /** One ranked entry. rankingValue is the figure the ranking is based on. */
    public record HotspotView(HotspotTargetType targetType, HotspotType hotspotType, String targetPath,
            Long componentId, int modificationCount, int distinctContributors, long linesAdded,
            long linesDeleted, int reworkCount, int activeMonths, long rankingValue, BigDecimal score,
            int rankPosition) {
    }

    private record Ranking(HotspotType type, ToLongFunction<Activity> value, Predicate<Activity> qualifies) {
    }

    private static final List<Ranking> RANKINGS = List.of(
            new Ranking(HotspotType.MOST_CHANGED, Activity::modifications, a -> a.modifications() >= 2),
            new Ranking(HotspotType.REWORK, Activity::rework, a -> a.rework() >= 1),
            new Ranking(HotspotType.VOLATILE, a -> a.linesAdded() + a.linesDeleted(),
                    a -> a.modifications() >= 2 && a.linesAdded() + a.linesDeleted() > 0),
            new Ranking(HotspotType.LONG_TERM, Activity::activeMonths, a -> a.activeMonths() >= 3));

    private final HotspotStore store;
    private final HotspotJpaRepository hotspots;
    private final RepositoryRegistrationService repositories;
    private final AnalysisWindows windows;
    private final EntityManager entityManager;
    private final Clock clock;

    public HotspotService(HotspotStore store, HotspotJpaRepository hotspots,
            RepositoryRegistrationService repositories, AnalysisWindows windows, EntityManager entityManager,
            Clock clock) {
        this.store = store;
        this.hotspots = hotspots;
        this.repositories = repositories;
        this.windows = windows;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /** Computes hotspots from scanned history for any window. Nothing is stored. */
    @Transactional(readOnly = true)
    public List<HotspotView> compute(long repositoryId, AnalysisWindow window, HotspotTargetType targetType,
            HotspotType hotspotType, int limit) {
        repositories.get(repositoryId); // 404 for an unknown repository
        return rank(repositoryId, window, Math.min(Math.max(limit, 1), MAX_LIMIT)).stream()
                .filter(view -> targetType == null || view.targetType() == targetType)
                .filter(view -> hotspotType == null || view.hotspotType() == hotspotType)
                .toList();
    }

    /**
     * Stores the hotspots of the five standard windows as they stand after a scan, replacing
     * any snapshot already taken for the same window and end date. Snapshots from earlier
     * dates are kept: they are the history that period comparison is built on.
     */
    @Transactional
    public int snapshot(long repositoryId, long scanId) {
        CodeRepository repository = entityManager.getReference(CodeRepository.class, repositoryId);
        RepositoryScan scan = entityManager.getReference(RepositoryScan.class, scanId);
        Instant generatedAt = clock.instant();
        int stored = 0;
        for (AnalysisWindow window : windows.standardWindows()) {
            hotspots.deleteSnapshot(repositoryId, window.getType(), window.getEnd());
            for (HotspotView view : rank(repositoryId, window, SNAPSHOT_LIMIT)) {
                Hotspot hotspot = new Hotspot();
                hotspot.setRepository(repository);
                hotspot.setScan(scan);
                hotspot.setWindow(window);
                hotspot.setTargetType(view.targetType());
                hotspot.setHotspotType(view.hotspotType());
                hotspot.setTargetPath(view.targetPath());
                if (view.componentId() != null) {
                    hotspot.setComponent(entityManager.getReference(Component.class, view.componentId()));
                }
                hotspot.setModificationCount(view.modificationCount());
                hotspot.setDistinctContributors(view.distinctContributors());
                hotspot.setLinesAdded(clampToInt(view.linesAdded()));
                hotspot.setLinesDeleted(clampToInt(view.linesDeleted()));
                hotspot.setReworkCount(view.reworkCount());
                hotspot.setScore(view.score());
                hotspot.setRankPosition(view.rankPosition());
                hotspot.setGeneratedAt(generatedAt);
                entityManager.persist(hotspot);
                stored++;
            }
        }
        return stored;
    }

    private List<HotspotView> rank(long repositoryId, AnalysisWindow window, int limit) {
        Instant from = window.startInstant();
        Instant to = window.endExclusiveInstant();
        List<HotspotView> result = new ArrayList<>();
        rank(HotspotTargetType.FILE, store.byFile(repositoryId, from, to, REWORK_DAYS), limit, result);
        rank(HotspotTargetType.FOLDER, store.byFolder(repositoryId, from, to, REWORK_DAYS), limit, result);
        rank(HotspotTargetType.COMPONENT, store.byComponent(repositoryId, from, to, REWORK_DAYS), limit, result);
        return result;
    }

    private static void rank(HotspotTargetType targetType, List<Activity> activity, int limit,
            List<HotspotView> result) {
        for (Ranking ranking : RANKINGS) {
            List<Activity> ranked = activity.stream()
                    .filter(ranking.qualifies())
                    .sorted(Comparator.comparingLong(ranking.value()).reversed()
                            .thenComparing(Comparator.comparingInt(Activity::modifications).reversed())
                            .thenComparing(Activity::target))
                    .limit(limit)
                    .toList();
            if (ranked.isEmpty()) {
                continue;
            }
            long highest = ranking.value().applyAsLong(ranked.get(0));
            int position = 0;
            for (Activity a : ranked) {
                long value = ranking.value().applyAsLong(a);
                BigDecimal score = BigDecimal.valueOf(value * 100).divide(BigDecimal.valueOf(highest), 2,
                        RoundingMode.HALF_UP);
                result.add(new HotspotView(targetType, ranking.type(), a.target(), a.componentId(),
                        a.modifications(), a.contributors(), a.linesAdded(), a.linesDeleted(), a.rework(),
                        a.activeMonths(), value, score, ++position));
            }
        }
    }

    private static int clampToInt(long value) {
        return (int) Math.min(value, Integer.MAX_VALUE);
    }
}
