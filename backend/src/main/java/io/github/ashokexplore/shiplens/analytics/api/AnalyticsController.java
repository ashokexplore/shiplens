package io.github.ashokexplore.shiplens.analytics.api;

import io.github.ashokexplore.shiplens.analytics.application.AnalysisWindows;
import io.github.ashokexplore.shiplens.analytics.application.ComponentService;
import io.github.ashokexplore.shiplens.analytics.application.EffortAnalyticsService;
import io.github.ashokexplore.shiplens.analytics.application.EffortAnalyticsService.CategoryShare;
import io.github.ashokexplore.shiplens.analytics.application.EffortAnalyticsService.CommitEvidence;
import io.github.ashokexplore.shiplens.analytics.application.EffortAnalyticsService.EffortBreakdown;
import io.github.ashokexplore.shiplens.analytics.application.HotspotService;
import io.github.ashokexplore.shiplens.analytics.application.HotspotService.HotspotView;
import io.github.ashokexplore.shiplens.analytics.domain.Component;
import io.github.ashokexplore.shiplens.analytics.domain.ComponentSource;
import io.github.ashokexplore.shiplens.analytics.domain.ComponentType;
import io.github.ashokexplore.shiplens.analytics.domain.EffortCategory;
import io.github.ashokexplore.shiplens.analytics.domain.HotspotTargetType;
import io.github.ashokexplore.shiplens.analytics.domain.HotspotType;
import io.github.ashokexplore.shiplens.shared.domain.AnalysisWindow;
import io.github.ashokexplore.shiplens.shared.domain.WindowType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Effort breakdown, hotspots and components. Every analysis endpoint takes the same window
 * parameters: {@code window} (LAST_30_DAYS … LAST_365_DAYS, default LAST_90_DAYS) or
 * {@code window=CUSTOM} with {@code from} and {@code to} dates.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Analytics")
public class AnalyticsController {

    private final AnalysisWindows windows;
    private final EffortAnalyticsService effort;
    private final HotspotService hotspots;
    private final ComponentService components;

    public AnalyticsController(AnalysisWindows windows, EffortAnalyticsService effort, HotspotService hotspots,
            ComponentService components) {
        this.windows = windows;
        this.effort = effort;
        this.hotspots = hotspots;
        this.components = components;
    }

    public record WindowResponse(WindowType type, LocalDate start, LocalDate end) {

        static WindowResponse from(AnalysisWindow window) {
            return new WindowResponse(window.getType(), window.getStart(), window.getEnd());
        }
    }

    public record EffortResponse(WindowResponse window, long classifiedCommits, long unclassifiedCommits,
            long mergeCommits, List<CategoryShare> categories) {

        public static EffortResponse from(EffortBreakdown breakdown) {
            return new EffortResponse(WindowResponse.from(breakdown.window()), breakdown.classifiedCommits(),
                    breakdown.unclassifiedCommits(), breakdown.mergeCommits(), breakdown.categories());
        }
    }

    public record HotspotsResponse(WindowResponse window, int reworkWindowDays, List<HotspotView> hotspots) {
    }

    public record ComponentRequest(@NotBlank @Size(max = 200) String name, @Size(max = 1000) String path,
            ComponentType componentType, Boolean active, Long version) {
    }

    public record ComponentResponse(Long id, Long repositoryId, String name, String path,
            ComponentType componentType, ComponentSource source, boolean active, long version) {

        static ComponentResponse from(Component component) {
            return new ComponentResponse(component.getId(), component.getRepository().getId(),
                    component.getName(), component.getPath(), component.getComponentType(),
                    component.getSource(), component.isActive(), component.getVersion());
        }
    }

    @GetMapping("/applications/{appCode}/effort")
    @Operation(summary = "Engineering effort by category for an application in a time window")
    public EffortResponse effort(@PathVariable String appCode,
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) WindowType window,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return EffortResponse.from(effort.breakdown(appCode, repositoryId, windows.resolve(window, from, to)));
    }

    @GetMapping("/applications/{appCode}/effort/commits")
    @Operation(summary = "Classified commits with the rule and keyword that decided each category")
    public List<CommitEvidence> effortCommits(@PathVariable String appCode,
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) EffortCategory category,
            @RequestParam(required = false) WindowType window,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return effort.commits(appCode, repositoryId, category, windows.resolve(window, from, to), page, size);
    }

    @GetMapping("/repositories/{repositoryId}/hotspots")
    @Operation(summary = "Ranked hotspots (files, folders, components) for a repository in a time window")
    public HotspotsResponse hotspots(@PathVariable long repositoryId,
            @RequestParam(required = false) HotspotTargetType targetType,
            @RequestParam(required = false) HotspotType hotspotType,
            @RequestParam(required = false) WindowType window,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "20") int limit) {
        AnalysisWindow resolved = windows.resolve(window, from, to);
        return new HotspotsResponse(WindowResponse.from(resolved), HotspotService.REWORK_DAYS,
                hotspots.compute(repositoryId, resolved, targetType, hotspotType, limit));
    }

    @GetMapping("/repositories/{repositoryId}/components")
    @Operation(summary = "Components of a repository (auto-detected top-level folders and user-defined)")
    public List<ComponentResponse> components(@PathVariable long repositoryId) {
        return components.list(repositoryId).stream().map(ComponentResponse::from).toList();
    }

    @PostMapping("/repositories/{repositoryId}/components")
    @Operation(summary = "Define a component for a folder path")
    public ResponseEntity<ComponentResponse> createComponent(@PathVariable long repositoryId,
            @Valid @RequestBody ComponentRequest request) {
        if (request.path() == null || request.path().isBlank()) {
            throw new io.github.ashokexplore.shiplens.shared.error.InvalidRequestException("'path' is required.");
        }
        Component created = components.create(repositoryId, request.name(), request.path(),
                request.componentType());
        return ResponseEntity.created(URI.create("/api/v1/components/" + created.getId()))
                .body(ComponentResponse.from(created));
    }

    @PutMapping("/components/{componentId}")
    @Operation(summary = "Rename, re-type or (de)activate a component; its path cannot change")
    public ComponentResponse updateComponent(@PathVariable long componentId,
            @Valid @RequestBody ComponentRequest request) {
        if (request.version() == null) {
            throw new io.github.ashokexplore.shiplens.shared.error.InvalidRequestException("'version' is required.");
        }
        return ComponentResponse.from(components.update(componentId, request.name(), request.componentType(),
                request.active() == null || request.active(), request.version()));
    }
}
