package io.github.ashokexplore.shiplens.intelligence.domain;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The name a change merged into the main branch is shown under. A commit made directly on the
 * branch (including a squash merge) uses its subject. A merge commit uses the title written in
 * its message body, which is where pull-request merges put it; without one, the merged branch's
 * name is turned into words.
 */
public final class ChangeTitle {

    private static final int MAX = 200;
    private static final Pattern[] BRANCH = {
            Pattern.compile("^Merge pull request #\\d+ from (\\S+)$"),
            Pattern.compile("^Merged in (\\S+) \\(pull request #\\d+\\)$"),
            Pattern.compile("^Merge (?:remote-tracking )?branch '([^']+)'.*$")};

    private ChangeTitle() {
    }

    /** @param message the full commit message; only read for a merge commit and may be null */
    public static String of(String subject, String message, boolean merge) {
        if (!merge) {
            return subject;
        }
        if (message != null) {
            String title = message.lines().skip(1).map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#")).findFirst().orElse(null);
            if (title != null) {
                return title.length() <= MAX ? title : title.substring(0, MAX);
            }
        }
        for (Pattern pattern : BRANCH) {
            Matcher matcher = pattern.matcher(subject);
            if (matcher.matches()) {
                String words = fromBranch(matcher.group(1));
                if (!words.isEmpty()) {
                    return words;
                }
            }
        }
        return subject;
    }

    /** feature/order-search becomes "Order search". */
    private static String fromBranch(String branch) {
        String name = branch.substring(branch.lastIndexOf('/') + 1).replaceAll("[-_]+", " ").strip();
        return name.isEmpty() ? name : name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }
}
