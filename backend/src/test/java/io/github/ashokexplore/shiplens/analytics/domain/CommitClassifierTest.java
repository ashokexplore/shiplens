package io.github.ashokexplore.shiplens.analytics.domain;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ashokexplore.shiplens.analytics.domain.CommitClassifier.Classification;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

/** The rule engine in isolation, using the same default rules the V2 migration seeds. */
class CommitClassifierTest {

    private final CommitClassifier defaults = new CommitClassifier(defaultRules());

    @ParameterizedTest(name = "\"{0}\" -> {1} ({2})")
    @CsvSource(textBlock = """
            Implement order intake screen,                 FEATURE,        implement
            Added new export option,                       FEATURE,        new
            Fix null pointer in parser,                    BUG_FIX,        fix
            Fixed the login redirect,                      BUG_FIX,        fix
            Fixes for flaky upload,                        BUG_FIX,        fix
            Fixing date handling,                          BUG_FIX,        fix
            Resolve issues with paging,                    BUG_FIX,        issue
            Upgrade library for CVE-2026-1234,             SECURITY,       cve
            Bump dependencies,                             SECURITY,       dependency
            Optimized the order search query,              PERFORMANCE,    optimize
            Caching for lookup tables,                     PERFORMANCE,    cache
            More tests for intake,                         TESTING,        test
            Update README with setup steps,                DOCUMENTATION,  readme
            Tune CI pipeline,                              INFRASTRUCTURE, pipeline
            Refactored billing service,                    TECHNICAL_DEBT, refactor
            Simplified validation,                         TECHNICAL_DEBT, simplify
            Renamed Invoice to Bill,                       REFACTORING,    rename
            Moved helpers into util package,               REFACTORING,    move
            """)
    void categorizesByKeywordIncludingCommonWordEndings(String subject, EffortCategory category, String keyword) {
        Classification result = defaults.classify(subject, subject, List.of());

        assertThat(result.category()).isEqualTo(category);
        assertThat(result.matchedKeyword()).isEqualTo(keyword);
        assertThat(result.ruleId()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({
            "Update circle layout",            // 'ci' must not match inside 'circle'
            "Handle prefix and suffix",        // 'fix' must not match inside 'prefix'
            "Address review comments",         // 'add' must not match inside 'address'
            "Latest wording for banner",       // 'test' must not match inside 'latest'
            "Bump version to 2.4.0"
    })
    void matchesWholeWordsOnly(String subject) {
        Classification result = defaults.classify(subject, subject, List.of());

        assertThat(result.category()).isEqualTo(EffortCategory.UNCATEGORIZED);
        assertThat(result.ruleId()).isNull();
        assertThat(result.matchedKeyword()).isNull();
    }

    @Test
    void lowestPriorityNumberWinsWhenSeveralRulesMatch() {
        // "security" (priority 10) beats "fix" (20) beats "add" (90).
        assertThat(defaults.classify("Add fix for security hole", null, List.of()).category())
                .isEqualTo(EffortCategory.SECURITY);
        assertThat(defaults.classify("Add fix for crash", null, List.of()).category())
                .isEqualTo(EffortCategory.BUG_FIX);
    }

    @Test
    void subjectDecidesBeforeTheBodyIsConsidered() {
        String subject = "Implement export";
        String message = subject + "\n\nThis also happens to fix a security bug.";
        assertThat(defaults.classify(subject, message, List.of()).category()).isEqualTo(EffortCategory.FEATURE);

        String vague = "Update export";
        assertThat(defaults.classify(vague, vague + "\n\nFixes the rounding defect.", List.of()).category())
                .as("body is used when the subject matches nothing").isEqualTo(EffortCategory.BUG_FIX);
    }

    @Test
    void disabledRulesAreIgnored() {
        List<RuleConfiguration> rules = defaultRules();
        rules.stream().filter(rule -> rule.getCategory() == EffortCategory.BUG_FIX)
                .forEach(rule -> rule.setEnabled(false));

        assertThat(new CommitClassifier(rules).classify("Fix crash", null, List.of()).category())
                .isEqualTo(EffortCategory.UNCATEGORIZED);
    }

    @Test
    void filePathRulesMatchWholePathSegmentsAndPhrasesMatchInSequence() {
        List<RuleConfiguration> rules = defaultRules();
        rules.add(rule(100L, "Pipelines by path", EffortCategory.INFRASTRUCTURE, 5, MatchTarget.FILE_PATH,
                "github/workflows", "Dockerfile"));
        rules.add(rule(101L, "Reverts", EffortCategory.BUG_FIX, 6, MatchTarget.COMMIT_MESSAGE, "this reverts commit"));
        CommitClassifier classifier = new CommitClassifier(rules);

        assertThat(classifier.usesFilePaths()).isTrue();
        assertThat(defaults.usesFilePaths()).isFalse();
        Classification byPath = classifier.classify("Tweak things", null,
                List.of("src/App.java", ".github/workflows/build.yml"));
        assertThat(byPath.category()).isEqualTo(EffortCategory.INFRASTRUCTURE);
        assertThat(byPath.matchedKeyword()).isEqualTo("github/workflows");
        assertThat(byPath.ruleName()).isEqualTo("Pipelines by path");

        assertThat(classifier.classify("Tweak things", null, List.of("src/workflows/github.txt")).category())
                .as("words must be adjacent and in order").isEqualTo(EffortCategory.UNCATEGORIZED);
        assertThat(classifier.classify("Revert \"Add x\"", "Revert \"Add x\"\n\nThis reverts commit abc123.",
                List.of()).category()).isEqualTo(EffortCategory.FEATURE);
        assertThat(classifier.classify("Roll back", "Roll back\n\nThis reverts commit abc123.", List.of())
                .matchedKeyword()).isEqualTo("this reverts commit");
    }

    @Test
    void sameInputAlwaysGivesTheSameResult() {
        Classification first = defaults.classify("Fix and optimize cache", null, List.of());
        for (int i = 0; i < 20; i++) {
            assertThat(new CommitClassifier(defaultRules()).classify("Fix and optimize cache", null, List.of()))
                    .isEqualTo(first);
        }
    }

    private static List<RuleConfiguration> defaultRules() {
        List<RuleConfiguration> rules = new ArrayList<>();
        rules.add(rule(1L, "Security", EffortCategory.SECURITY, 10, MatchTarget.COMMIT_MESSAGE,
                "security", "vulnerability", "dependency", "cve"));
        rules.add(rule(2L, "Bug Fix", EffortCategory.BUG_FIX, 20, MatchTarget.COMMIT_MESSAGE,
                "fix", "bug", "issue", "defect", "hotfix"));
        rules.add(rule(3L, "Performance", EffortCategory.PERFORMANCE, 30, MatchTarget.COMMIT_MESSAGE,
                "performance", "optimize", "latency", "cache", "speed"));
        rules.add(rule(4L, "Testing", EffortCategory.TESTING, 40, MatchTarget.COMMIT_MESSAGE,
                "test", "tests", "junit", "coverage", "mock"));
        rules.add(rule(5L, "Documentation", EffortCategory.DOCUMENTATION, 50, MatchTarget.COMMIT_MESSAGE,
                "docs", "documentation", "readme", "javadoc", "changelog"));
        rules.add(rule(6L, "Infrastructure", EffortCategory.INFRASTRUCTURE, 60, MatchTarget.COMMIT_MESSAGE,
                "build", "pipeline", "ci", "deploy", "docker", "gradle", "config"));
        rules.add(rule(7L, "Technical Debt", EffortCategory.TECHNICAL_DEBT, 70, MatchTarget.COMMIT_MESSAGE,
                "refactor", "cleanup", "restructure", "simplify", "deprecate"));
        rules.add(rule(8L, "Refactoring", EffortCategory.REFACTORING, 80, MatchTarget.COMMIT_MESSAGE,
                "rename", "extract", "reorganize", "modularize", "move"));
        rules.add(rule(9L, "Feature", EffortCategory.FEATURE, 90, MatchTarget.COMMIT_MESSAGE,
                "feature", "enhancement", "new", "implement", "add"));
        return rules;
    }

    private static RuleConfiguration rule(Long id, String name, EffortCategory category, int priority,
            MatchTarget target, String... keywords) {
        RuleConfiguration rule = new RuleConfiguration();
        ReflectionTestUtils.setField(rule, "id", id);
        rule.setName(name);
        rule.setCategory(category);
        rule.setPriority(priority);
        rule.setMatchTarget(target);
        rule.setKeywords(new ArrayList<>(List.of(keywords)));
        return rule;
    }
}
