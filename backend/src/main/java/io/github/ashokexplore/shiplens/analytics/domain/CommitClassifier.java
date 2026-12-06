package io.github.ashokexplore.shiplens.analytics.domain;

import java.util.Comparator;
import java.util.List;

/**
 * The categorization rule engine (FR4). Pure and deterministic: the same rules and the same
 * commit always give the same category, and every result names the rule and keyword behind it.
 *
 * <p>Rules are tried in ascending priority (ties by id); the first rule with a matching keyword
 * wins. Commit-message rules are tried against the subject line first and against the rest of
 * the message only if no rule matched the subject, because the subject states the intent and
 * bodies often mention unrelated words. File-path rules match when any changed path contains
 * the keyword as a whole word. A commit matching nothing is UNCATEGORIZED.
 */
public final class CommitClassifier {

    /** The outcome for one commit. Rule id and keyword are null when nothing matched. */
    public record Classification(EffortCategory category, Long ruleId, String ruleName, String matchedKeyword) {

        static final Classification UNCATEGORIZED = new Classification(EffortCategory.UNCATEGORIZED, null, null, null);
    }

    private record CompiledKeyword(String keyword, List<String> stems) {
    }

    private record CompiledRule(Long id, String name, EffortCategory category, MatchTarget target,
            List<CompiledKeyword> keywords) {
    }

    private final List<CompiledRule> rules;
    private final boolean usesFilePaths;

    /** @param rules any rules; disabled ones are ignored */
    public CommitClassifier(List<RuleConfiguration> rules) {
        this.rules = rules.stream()
                .filter(RuleConfiguration::isEnabled)
                .sorted(Comparator.comparingInt(RuleConfiguration::getPriority)
                        .thenComparing(RuleConfiguration::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(rule -> new CompiledRule(rule.getId(), rule.getName(), rule.getCategory(),
                        rule.getMatchTarget(), rule.getKeywords().stream()
                                .map(keyword -> new CompiledKeyword(keyword, KeywordMatcher.stems(keyword)))
                                .filter(keyword -> !keyword.stems().isEmpty())
                                .toList()))
                .toList();
        this.usesFilePaths = this.rules.stream().anyMatch(rule -> rule.target() == MatchTarget.FILE_PATH);
    }

    /** Whether callers need to supply changed file paths at all. */
    public boolean usesFilePaths() {
        return usesFilePaths;
    }

    public Classification classify(String subject, String fullMessage, List<String> filePaths) {
        List<String> subjectStems = KeywordMatcher.stems(subject);
        List<List<String>> pathStems = usesFilePaths
                ? filePaths.stream().map(KeywordMatcher::stems).toList()
                : List.of();

        Classification result = firstMatch(subjectStems, pathStems);
        if (result == null && fullMessage != null && !fullMessage.equals(subject)) {
            result = firstMatch(KeywordMatcher.stems(fullMessage), List.of());
        }
        return result == null ? Classification.UNCATEGORIZED : result;
    }

    private Classification firstMatch(List<String> messageStems, List<List<String>> pathStems) {
        for (CompiledRule rule : rules) {
            for (CompiledKeyword keyword : rule.keywords()) {
                boolean hit = rule.target() == MatchTarget.COMMIT_MESSAGE
                        ? KeywordMatcher.matches(messageStems, keyword.stems())
                        : pathStems.stream().anyMatch(path -> KeywordMatcher.matches(path, keyword.stems()));
                if (hit) {
                    return new Classification(rule.category(), rule.id(), rule.name(), keyword.keyword());
                }
            }
        }
        return null;
    }
}
