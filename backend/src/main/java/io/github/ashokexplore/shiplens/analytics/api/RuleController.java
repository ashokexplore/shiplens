package io.github.ashokexplore.shiplens.analytics.api;

import io.github.ashokexplore.shiplens.analytics.application.ClassificationService;
import io.github.ashokexplore.shiplens.analytics.application.ClassificationService.ReclassificationResult;
import io.github.ashokexplore.shiplens.analytics.application.RuleService;
import io.github.ashokexplore.shiplens.analytics.application.RuleService.RuleDefinition;
import io.github.ashokexplore.shiplens.analytics.domain.CommitClassifier.Classification;
import io.github.ashokexplore.shiplens.analytics.domain.EffortCategory;
import io.github.ashokexplore.shiplens.analytics.domain.MatchTarget;
import io.github.ashokexplore.shiplens.analytics.domain.RuleConfiguration;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/rules")
@Tag(name = "Categorization rules")
public class RuleController {

    private final RuleService rules;
    private final ClassificationService classification;

    public RuleController(RuleService rules, ClassificationService classification) {
        this.rules = rules;
        this.classification = classification;
    }

    public record RuleRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull EffortCategory category,
            @NotEmpty @Size(max = 50) List<@NotBlank @Size(max = 100) String> keywords,
            MatchTarget matchTarget,
            @NotNull @Min(1) @Max(100000) Integer priority,
            Boolean enabled,
            Long version) {

        RuleDefinition toDefinition() {
            return new RuleDefinition(name, category, keywords, matchTarget, priority,
                    enabled == null || enabled);
        }
    }

    public record RuleResponse(Long id, String name, EffortCategory category, List<String> keywords,
            MatchTarget matchTarget, int priority, boolean enabled, boolean systemDefault, long version,
            Instant updatedAt, String updatedBy) {

        static RuleResponse from(RuleConfiguration rule) {
            return new RuleResponse(rule.getId(), rule.getName(), rule.getCategory(),
                    List.copyOf(rule.getKeywords()), rule.getMatchTarget(), rule.getPriority(),
                    rule.isEnabled(), rule.isSystemDefault(), rule.getVersion(), rule.getUpdatedAt(),
                    rule.getUpdatedBy());
        }
    }

    public record PreviewRequest(@NotBlank @Size(max = 10000) String message,
            @Size(max = 500) List<@Size(max = 1000) String> filePaths) {
    }

    public record PreviewResponse(EffortCategory category, Long ruleId, String ruleName, String matchedKeyword) {
    }

    @GetMapping
    @Operation(summary = "All rules in evaluation order (lowest priority number first)")
    public List<RuleResponse> list() {
        return rules.list().stream().map(RuleResponse::from).toList();
    }

    @PostMapping
    @Operation(summary = "Create a rule")
    public ResponseEntity<RuleResponse> create(@Valid @RequestBody RuleRequest request) {
        RuleConfiguration created = rules.create(request.toDefinition());
        return ResponseEntity.created(URI.create("/api/v1/rules/" + created.getId()))
                .body(RuleResponse.from(created));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a rule; 'version' must match the copy that was loaded")
    public RuleResponse update(@PathVariable long id, @Valid @RequestBody RuleRequest request) {
        if (request.version() == null) {
            throw new io.github.ashokexplore.shiplens.shared.error.InvalidRequestException("'version' is required.");
        }
        return RuleResponse.from(rules.update(id, request.toDefinition(), request.version()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a user-created rule (default rules can only be disabled)")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        rules.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/preview")
    @Operation(summary = "Show how the current rules would categorize a commit message; stores nothing")
    public PreviewResponse preview(@Valid @RequestBody PreviewRequest request) {
        Classification result = rules.preview(request.message(), request.filePaths());
        return new PreviewResponse(result.category(), result.ruleId(), result.ruleName(), result.matchedKeyword());
    }

    @PostMapping("/reclassify")
    @Operation(summary = "Re-apply the current rules to every scanned commit")
    public ReclassificationResult reclassify() {
        return classification.reclassifyAll();
    }
}
