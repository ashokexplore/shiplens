package io.github.ashokexplore.shiplens.analytics.application;

import io.github.ashokexplore.shiplens.analytics.domain.CommitClassifier;
import io.github.ashokexplore.shiplens.analytics.domain.CommitClassifier.Classification;
import io.github.ashokexplore.shiplens.analytics.domain.EffortCategory;
import io.github.ashokexplore.shiplens.analytics.domain.KeywordMatcher;
import io.github.ashokexplore.shiplens.analytics.domain.MatchTarget;
import io.github.ashokexplore.shiplens.analytics.domain.RuleConfiguration;
import io.github.ashokexplore.shiplens.analytics.persistence.RuleConfigurationJpaRepository;
import io.github.ashokexplore.shiplens.shared.audit.AuditTrail;
import io.github.ashokexplore.shiplens.shared.error.ConflictException;
import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import io.github.ashokexplore.shiplens.shared.error.ResourceNotFoundException;
import io.github.ashokexplore.shiplens.shared.error.StaleVersionException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administration of categorization rules (FR4). Changing a rule does not silently rewrite
 * history: existing classifications stay until a re-classification is requested.
 */
@Service
@Transactional
public class RuleService {

    static final String ENTITY_TYPE = "RuleConfiguration";
    private static final int MAX_KEYWORDS = 50;
    private static final int MAX_KEYWORD_LENGTH = 100;

    /** The editable part of a rule. */
    public record RuleDefinition(String name, EffortCategory category, List<String> keywords,
            MatchTarget matchTarget, int priority, boolean enabled) {
    }

    private final RuleConfigurationJpaRepository rules;
    private final AuditTrail auditTrail;

    public RuleService(RuleConfigurationJpaRepository rules, AuditTrail auditTrail) {
        this.rules = rules;
        this.auditTrail = auditTrail;
    }

    @Transactional(readOnly = true)
    public List<RuleConfiguration> list() {
        return rules.findAllByOrderByPriorityAscIdAsc();
    }

    @Transactional(readOnly = true)
    public RuleConfiguration get(long id) {
        return rules.findById(id).orElseThrow(() -> new ResourceNotFoundException("Rule not found."));
    }

    public RuleConfiguration create(RuleDefinition definition) {
        ensureNameFree(definition.name(), null);
        RuleConfiguration rule = new RuleConfiguration();
        apply(rule, definition);
        RuleConfiguration saved = rules.saveAndFlush(rule);
        audit("RULE_CREATED", saved);
        return saved;
    }

    public RuleConfiguration update(long id, RuleDefinition definition, long expectedVersion) {
        RuleConfiguration rule = get(id);
        if (rule.getVersion() != expectedVersion) {
            throw new StaleVersionException("Rule was changed since it was loaded.");
        }
        ensureNameFree(definition.name(), id);
        apply(rule, definition);
        RuleConfiguration saved = rules.saveAndFlush(rule);
        audit("RULE_UPDATED", saved);
        return saved;
    }

    public void delete(long id) {
        RuleConfiguration rule = get(id);
        if (rule.isSystemDefault()) {
            throw new ConflictException("Default rules cannot be deleted. Disable the rule instead.");
        }
        rules.delete(rule);
        auditTrail.record("RULE_DELETED", ENTITY_TYPE, id, Map.of("name", rule.getName()));
    }

    /** Shows which rule and keyword the current rules would pick for a message, without storing anything. */
    @Transactional(readOnly = true)
    public Classification preview(String message, List<String> filePaths) {
        String text = message == null ? "" : message;
        String subject = text.lines().findFirst().orElse("");
        return new CommitClassifier(rules.findByEnabledTrueOrderByPriorityAsc())
                .classify(subject, text, filePaths == null ? List.of() : filePaths);
    }

    private void apply(RuleConfiguration rule, RuleDefinition definition) {
        if (definition.category() == EffortCategory.UNCATEGORIZED) {
            throw new InvalidRequestException(
                    "UNCATEGORIZED is assigned automatically when no rule matches; a rule cannot target it.");
        }
        rule.setName(definition.name().strip());
        rule.setCategory(definition.category());
        rule.setKeywords(new ArrayList<>(normalise(definition.keywords())));
        rule.setMatchTarget(definition.matchTarget() == null ? MatchTarget.COMMIT_MESSAGE : definition.matchTarget());
        rule.setPriority(definition.priority());
        rule.setEnabled(definition.enabled());
    }

    private static Set<String> normalise(List<String> keywords) {
        Set<String> result = new LinkedHashSet<>();
        for (String keyword : keywords == null ? List.<String>of() : keywords) {
            if (keyword == null || keyword.isBlank()) {
                continue;
            }
            String value = keyword.strip().toLowerCase(Locale.ROOT);
            if (value.length() > MAX_KEYWORD_LENGTH) {
                throw new InvalidRequestException("A keyword may be at most " + MAX_KEYWORD_LENGTH + " characters.");
            }
            if (KeywordMatcher.stems(value).isEmpty()) {
                throw new InvalidRequestException("A keyword must contain at least one letter or digit.");
            }
            result.add(value);
        }
        if (result.isEmpty()) {
            throw new InvalidRequestException("A rule needs at least one keyword.");
        }
        if (result.size() > MAX_KEYWORDS) {
            throw new InvalidRequestException("A rule may have at most " + MAX_KEYWORDS + " keywords.");
        }
        return result;
    }

    private void ensureNameFree(String name, Long selfId) {
        rules.findByNameIgnoreCase(name.strip())
                .filter(existing -> !existing.getId().equals(selfId))
                .ifPresent(existing -> {
                    throw new ConflictException("A rule named '" + existing.getName() + "' already exists.");
                });
    }

    private void audit(String action, RuleConfiguration rule) {
        auditTrail.record(action, ENTITY_TYPE, rule.getId(), Map.of("name", rule.getName(),
                "category", rule.getCategory().name(), "keywords", rule.getKeywords(),
                "priority", rule.getPriority(), "enabled", rule.isEnabled()));
    }
}
