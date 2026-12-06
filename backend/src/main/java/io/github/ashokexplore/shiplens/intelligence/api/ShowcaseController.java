package io.github.ashokexplore.shiplens.intelligence.api;

import io.github.ashokexplore.shiplens.analytics.application.AnalysisWindows;
import io.github.ashokexplore.shiplens.intelligence.application.ShowcaseService;
import io.github.ashokexplore.shiplens.intelligence.application.ShowcaseService.DeploymentView;
import io.github.ashokexplore.shiplens.intelligence.application.ShowcaseService.ReleaseView;
import io.github.ashokexplore.shiplens.intelligence.application.ShowcaseService.RepositoryView;
import io.github.ashokexplore.shiplens.intelligence.application.ShowcaseService.ShowcaseView;
import io.github.ashokexplore.shiplens.intelligence.application.ShowcaseService.ThemeShare;
import io.github.ashokexplore.shiplens.intelligence.application.ShowcaseService.Totals;
import io.github.ashokexplore.shiplens.shared.domain.WindowType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The delivery showcase: what an application deployed, change by change, by business theme and by release. */
@RestController
@RequestMapping("/api/v1/applications/{appCode}/showcase")
@Tag(name = "Showcase")
public class ShowcaseController {

    private final ShowcaseService showcase;
    private final AnalysisWindows windows;

    public ShowcaseController(ShowcaseService showcase, AnalysisWindows windows) {
        this.showcase = showcase;
        this.windows = windows;
    }

    public record ShowcaseResponse(String appCode, String name, String businessArea, Long repositoryId,
            WindowResponse window, Totals totals, List<DeploymentView> deployments, List<ThemeShare> themes,
            List<ReleaseView> releases,
            List<RepositoryView> repositories) {

        static ShowcaseResponse from(ShowcaseView view) {
            return new ShowcaseResponse(view.appCode(), view.name(), view.businessArea(), view.repositoryId(),
                    WindowResponse.from(view.window()), view.totals(), view.deployments(), view.themes(),
                    view.releases(),
                    view.repositories());
        }
    }

    @GetMapping
    @Operation(summary = "What an application deployed in a time window: each deployment with what it changed and its "
            + "business benefit, effort by business theme, "
            + "each release with its share of effort, and its repositories")
    public ShowcaseResponse showcase(@PathVariable String appCode,
            @RequestParam(required = false) Long repositoryId,
            @RequestParam(required = false) WindowType window,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ShowcaseResponse.from(showcase.showcase(appCode, repositoryId, windows.resolve(window, from, to)));
    }
}
