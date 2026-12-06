package io.github.ashokexplore.shiplens.intelligence.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a deployment changed and how those changes help the business. A deployment is one change
 * merged into the main branch.
 *
 * <p>Every change is listed once, under the business theme of its kind of work. The changes are
 * the subjects of the commits a merge brought in; a squash merge or direct commit lists the lines
 * of its own message. The benefit of each theme is written from its changes: it names them and
 * says what work of that kind is for.
 *
 * <p>Nothing is invented. Text is taken as written, minus commit-convention prefixes, ticket and
 * pull-request numbers, list markers, Git trailers, work-in-progress markers, repeats, and lines
 * that only say which branch was merged into which. A deployment whose own name only says that
 * (for example "QA to main") is named after its changes instead: its leading change and how many
 * others came with it.
 *
 * <p>Lines written by build automation say nothing about the application, so they are gathered:
 * image tags, image promotions and Docker file updates become one modernization line, CI/CD and
 * workflow updates another, and lines
 * that differ only in a build or run number are listed once without the number.
 *
 * <p>Themes are listed with business functionality first and modernization last.
 *
 * <p>A deployment's text (its changes and benefits together) is kept to {@link #MAX_WORDS} words.
 * When it would be longer, each theme keeps its most descriptive changes, taken in turn across
 * the themes, and one closing line names the subjects the rest of that theme's work was about:
 * the words that occur most often in the changes left out.
 */
public final class DeploymentStory {

    /** Changes named in a benefit sentence; the rest are counted in it. */
    static final int NAMED_IN_BENEFIT = 3;

    private static final int MAX_LENGTH = 200;
    private static final Pattern LIST_MARKER = Pattern.compile("^(?:[-*•]+|\\d+[.)])\\s+(?:\\[[ xX]]\\s+)?");
    private static final Pattern CONVENTION = Pattern.compile(
            "(?i)^(?:feat|feature|fix|bugfix|hotfix|chore|docs?|refactor|test|tests|perf|build|ci|style|revert)"
                    + "(?:\\([^)]*\\))?!?:\\s*");
    private static final Pattern TICKET = Pattern.compile("^\\[?[A-Z][A-Z0-9]+-\\d+]?[\\s:|-]+");
    private static final Pattern PULL_REQUEST_NUMBER = Pattern.compile("\\s*\\(#\\d+\\)$");
    private static final Pattern SKIP_MARKER = Pattern.compile("(?i)\\s*\\[(?:skip ci|ci skip|skip-ci)]");
    private static final Pattern TRAILER = Pattern.compile(
            "(?i)^(?:[a-z-]+-by|change-id|refs?|closes|fixes|resolves|see also|cc|bug|issue|ticket)\\s*:.*");
    private static final Pattern NOISE = Pattern.compile(
            "(?i)^(?:wip\\b|fixup!|squash!|merge (?:branch|pull request|remote-tracking)|merged in ).*");
    /** Lines the build pipeline writes: image tags, image promotions, Docker file updates. */
    private static final Pattern PIPELINE = Pattern.compile(
            "(?i)^(?:.*\\bimage[ -]?tags?\\b.*|promote\\b.*\\bimage\\b.*"
                    + "|(?:(?:add|added|update|updated|fix|fixed|change|changed)\\s+)?docker(?:[ -]?file)?(?:\\s+\\w+)?)$");
    /** The most words one deployment's changes and benefits may run to. */
    public static final int MAX_WORDS = 500;
    /** Words set aside for each theme's closing line when changes are left out. */
    private static final int CLOSING_WORDS = 12;
    private static final int SUBJECTS = 5;
    static final String CLOSING = "Further work on ";
    /** Lines about the build pipeline itself. */
    private static final Pattern BUILD = Pattern.compile(
            "(?i)^.*(?:\\bci ?/ ?cd\\b|\\bcicd\\b|\\bworkflows?\\b|\\btrigger build\\b|\\brunner\\b"
                    + "|\\bruns-on\\b|\\bself-hosted\\b|\\bpipeline\\b).*$");
    static final String BUILD_LINE = "Build and deployment pipeline (CI/CD) updates";
    /** Words that say nothing about what a change is about. */
    private static final Set<String> FILLER = Set.of("add", "added", "adding", "update", "updated", "updates",
            "updating", "fix", "fixed", "fixes", "fixing", "change", "changed", "changes", "commit", "commits",
            "initial", "new", "the", "and", "for", "with", "from", "into", "that", "this", "more", "some", "other",
            "issue", "issues", "file", "files", "code", "related", "based", "latest", "remove", "removed", "merge",
            "merged", "use", "using", "make", "made", "also", "minor", "improved", "improve", "resolve", "resolved",
            "implement", "implemented", "create", "created", "set", "all", "not", "are", "was", "has", "have");
    static final String PIPELINE_TITLE = "Container image and deployment pipeline update";
    private static final int MAX_TITLE_LEAD = 90;
    static final String PIPELINE_LINE = "Container images rebuilt and promoted through the deployment pipeline";
    /** A build, run or image number. */
    private static final Pattern RUN_NUMBER = Pattern.compile("\\s*#?\\b\\d{5,}\\b");
    /** Business functionality first, modernization last. */
    private static final List<ValueTheme> ORDER = List.of(ValueTheme.NEW_CAPABILITIES, ValueTheme.OTHER,
            ValueTheme.SECURITY, ValueTheme.PERFORMANCE, ValueTheme.QUALITY, ValueTheme.KNOWLEDGE,
            ValueTheme.MODERNIZATION);
    /** Words that only say where a change came from or went to. */
    private static final Set<String> ROUTE_WORDS = Set.of("merge", "merged", "merging", "branch", "branches", "pull",
            "request", "pr", "from", "to", "into", "in", "with", "and", "sync", "synced", "promote", "promoted",
            "promotion", "release", "deploy", "deployment", "changes", "latest", "code", "update", "updates",
            "updated", "dev", "develop", "development", "qa", "uat", "sit", "test", "testing", "stage", "staging",
            "preprod", "prod", "production", "main", "master", "origin", "back");

    /**
     * One commit of the deployment.
     *
     * @param theme the theme of its kind of work; null when it was not categorized
     */
    public record Change(String subject, ValueTheme theme) {
    }

    /**
     * The changes of one theme.
     *
     * @param changes the changes of the theme, oldest first, each once; shortened when the
     *                deployment's text would run past {@link #MAX_WORDS}
     * @param benefit how these changes help the business
     * @param total   how many changes the theme has, including any not listed
     */
    public record Group(ValueTheme theme, List<String> changes, String benefit, int total) {
    }

    /** @param groups business functionality first, modernization last; never empty */
    public record Story(String title, List<Group> groups) {
    }

    private DeploymentStory() {
    }

    /**
     * @param title     the name the deployment would be shown under; see {@link ChangeTitle}
     * @param message   the full message of the commit that reached the main branch; may be null
     * @param merge     whether that commit is a merge
     * @param mainTheme the theme most of the deployment's commits fall in; null when none was categorized
     * @param commits   the commits that carry the deployment's work, oldest first
     */
    public static Story of(String title, String message, boolean merge, ValueTheme mainTheme, List<Change> commits) {
        ValueTheme main = mainTheme == null ? ValueTheme.OTHER : mainTheme;
        Map<ValueTheme, List<String>> byTheme = new EnumMap<>(ValueTheme.class);
        Set<String> seen = new HashSet<>();
        if (merge) {
            commits.forEach(commit -> add(byTheme, seen, commit.theme() == null ? ValueTheme.OTHER : commit.theme(),
                    commit.subject()));
        } else {
            if (message != null) {
                message.lines().skip(1).forEach(line -> add(byTheme, seen, main, line));
            }
            if (byTheme.isEmpty()) {
                add(byTheme, seen, main, title);
            }
        }
        if (byTheme.isEmpty()) {
            byTheme.put(main, new ArrayList<>());
        }

        List<Group> groups = byTheme.entrySet().stream()
                .sorted(Comparator.comparing(entry -> ORDER.indexOf(entry.getKey())))
                .map(entry -> new Group(entry.getKey(), List.copyOf(entry.getValue()),
                        benefit(entry.getKey(), entry.getValue()), entry.getValue().size()))
                .toList();
        return new Story(routeOnly(title) ? titleFrom(groups) : clean(title), summarize(groups));
    }

    /** The groups within {@link #MAX_WORDS} words; benefits are kept as written. */
    static List<Group> summarize(List<Group> groups) {
        int budget = MAX_WORDS - groups.stream().mapToInt(group -> words(group.benefit())).sum();
        int listed = groups.stream().flatMap(group -> group.changes().stream()).mapToInt(DeploymentStory::words)
                .sum();
        if (listed <= budget) {
            return groups;
        }
        budget -= groups.size() * CLOSING_WORDS;
        // Each theme offers its most descriptive changes first; a one- or two-word line says little.
        List<List<String>> offered = groups.stream().map(group -> group.changes().stream()
                .sorted(Comparator.comparing(change -> words(change) < 3)).toList()).toList();
        List<Set<String>> kept = groups.stream().map(group -> (Set<String>) new HashSet<String>()).toList();
        boolean room = true;
        for (int turn = 0; room; turn++) {
            boolean any = false;
            for (int index = 0; index < groups.size() && room; index++) {
                if (turn >= offered.get(index).size()) {
                    continue;
                }
                any = true;
                String change = offered.get(index).get(turn);
                if (turn > 0 && words(change) > budget) {
                    room = false;
                } else {
                    kept.get(index).add(change);
                    budget -= words(change);
                }
            }
            room &= any;
        }
        List<Group> summarized = new ArrayList<>();
        for (int index = 0; index < groups.size(); index++) {
            Group group = groups.get(index);
            Set<String> keep = kept.get(index);
            List<String> shown = new ArrayList<>(group.changes().stream().filter(keep::contains).toList());
            List<String> left = group.changes().stream().filter(change -> !keep.contains(change)).toList();
            if (!left.isEmpty()) {
                shown.add(closing(left));
            }
            summarized.add(new Group(group.theme(), List.copyOf(shown), group.benefit(), group.total()));
        }
        return summarized;
    }

    /** One line naming what the changes left out were about: their most frequent subjects. */
    private static String closing(List<String> left) {
        Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        Map<String, String> written = new java.util.HashMap<>();
        for (String change : left) {
            for (String word : change.split("[^A-Za-z0-9]+")) {
                String key = word.toLowerCase(Locale.ROOT);
                if (key.length() < 3 || FILLER.contains(key) || key.chars().allMatch(Character::isDigit)) {
                    continue;
                }
                counts.merge(key, 1, Integer::sum);
                written.putIfAbsent(key, word);
            }
        }
        List<String> subjects = counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(SUBJECTS)
                .map(entry -> written.get(entry.getKey())).toList();
        return subjects.isEmpty() ? "Further related work" : CLOSING + join(subjects);
    }

    private static int words(String text) {
        return text.isBlank() ? 0 : text.strip().split("\\s+").length;
    }

    /** Whether the text only says which branch went where, such as "QA to main". */
    static boolean routeOnly(String text) {
        String[] words = text.toLowerCase(Locale.ROOT).split("[^a-z]+");
        boolean any = false;
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (!ROUTE_WORDS.contains(word)) {
                return false;
            }
            any = true;
        }
        return any || text.isBlank();
    }

    /**
     * A name taken from the changes: the first change of the most important theme, and how many
     * other changes came with it. Pipeline lines are not counted and only name the deployment
     * when it carries nothing else.
     */
    private static String titleFrom(List<Group> groups) {
        List<String> changes = groups.stream().flatMap(group -> group.changes().stream()).toList();
        List<String> named = changes.stream()
                .filter(change -> !change.equals(PIPELINE_LINE) && !change.equals(BUILD_LINE)).toList();
        if (named.isEmpty()) {
            return changes.isEmpty() ? "Deployment to main" : PIPELINE_TITLE;
        }
        String lead = named.get(0);
        if (lead.length() > MAX_TITLE_LEAD) {
            int cut = lead.lastIndexOf(' ', MAX_TITLE_LEAD);
            lead = lead.substring(0, cut > 0 ? cut : MAX_TITLE_LEAD) + "…";
        }
        int others = named.size() - 1;
        return others == 0 ? lead : lead + " and " + others + (others == 1 ? " other feature" : " other features");
    }

    private static String benefit(ValueTheme theme, List<String> changes) {
        if (changes.isEmpty()) {
            return theme.benefit();
        }
        List<String> named = new ArrayList<>(
                changes.stream().limit(NAMED_IN_BENEFIT).map(change -> "“" + change + "”").toList());
        int others = changes.size() - named.size();
        if (others > 0) {
            named.add(others + (others == 1 ? " related feature" : " related features"));
        }
        return "With " + join(named) + ", this deployment " + theme.outcome() + ".";
    }

    private static String join(List<String> parts) {
        if (parts.size() == 1) {
            return parts.get(0);
        }
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
    }

    private static void add(Map<ValueTheme, List<String>> byTheme, Set<String> seen, ValueTheme theme, String raw) {
        String line = raw.strip();
        if (line.startsWith("#") || TRAILER.matcher(line).matches()) {
            return;
        }
        line = clean(line);
        if (line.length() < 4 || NOISE.matcher(line).matches() || routeOnly(line)) {
            return;
        }
        if (PIPELINE.matcher(line).matches()) {
            line = PIPELINE_LINE;
            theme = ValueTheme.MODERNIZATION;
        } else if (BUILD.matcher(line).matches()) {
            line = BUILD_LINE;
            theme = ValueTheme.MODERNIZATION;
        } else if (RUN_NUMBER.matcher(line).find()) {
            // Lines that differ only in a build or run number are one change.
            String numberless = RUN_NUMBER.matcher(line).replaceAll("").strip();
            if (numberless.length() >= 4) {
                line = numberless;
            }
        }
        String key = line.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
        if (!key.isEmpty() && seen.add(key)) {
            byTheme.computeIfAbsent(theme, ignored -> new ArrayList<>()).add(line);
        }
    }

    /** The text without list markers, commit-convention prefixes, ticket and pull-request numbers. */
    private static String clean(String raw) {
        String line = LIST_MARKER.matcher(raw.strip()).replaceFirst("");
        line = PULL_REQUEST_NUMBER.matcher(line).replaceFirst("");
        line = SKIP_MARKER.matcher(line).replaceAll("");
        line = TICKET.matcher(line).replaceFirst("");
        line = CONVENTION.matcher(line).replaceFirst("");
        line = TICKET.matcher(line).replaceFirst("").strip();
        if (line.endsWith(".")) {
            line = line.substring(0, line.length() - 1);
        }
        if (line.length() > MAX_LENGTH) {
            line = line.substring(0, MAX_LENGTH);
        }
        return line.isEmpty() ? line : line.substring(0, 1).toUpperCase(Locale.ROOT) + line.substring(1);
    }
}
