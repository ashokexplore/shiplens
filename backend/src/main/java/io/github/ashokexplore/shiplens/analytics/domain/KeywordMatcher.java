package io.github.ashokexplore.shiplens.analytics.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic whole-word keyword matching.
 *
 * <p>Text and keywords are split into words (runs of letters and digits) and each word is
 * reduced to a simple stem, so the keyword "fix" matches "fix", "fixes", "fixed" and "fixing"
 * but never "prefix" or "suffix", and "ci" never matches "circle". A keyword of several words
 * ("pull request") matches those words in sequence.
 */
public final class KeywordMatcher {

    private KeywordMatcher() {
    }

    /** Splits text into stemmed words. */
    public static List<String> stems(String text) {
        List<String> result = new ArrayList<>();
        if (text == null) {
            return result;
        }
        int start = -1;
        for (int i = 0; i <= text.length(); i++) {
            boolean wordChar = i < text.length() && Character.isLetterOrDigit(text.charAt(i));
            if (wordChar && start < 0) {
                start = i;
            } else if (!wordChar && start >= 0) {
                result.add(stem(text.substring(start, i)));
                start = -1;
            }
        }
        return result;
    }

    /** @return true when the keyword's words appear, in order and adjacent, in the text's words */
    public static boolean matches(List<String> textStems, List<String> keywordStems) {
        if (keywordStems.isEmpty() || keywordStems.size() > textStems.size()) {
            return false;
        }
        for (int i = 0; i <= textStems.size() - keywordStems.size(); i++) {
            if (textStems.subList(i, i + keywordStems.size()).equals(keywordStems)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Light suffix stripping, applied identically to text and keywords: plural and verb endings
     * are removed, then a trailing "e" is dropped and a trailing "y" becomes "i" so that
     * "optimize"/"optimizing" and "dependency"/"dependencies" meet at the same stem.
     */
    static String stem(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        if (w.length() > 5 && w.endsWith("ing")) {
            w = w.substring(0, w.length() - 3);
        } else if (w.length() > 4 && w.endsWith("ed")) {
            w = w.substring(0, w.length() - 2);
        } else if (w.length() > 4 && w.endsWith("es") && !w.endsWith("ss")) {
            w = w.substring(0, w.length() - 2);
        } else if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) {
            w = w.substring(0, w.length() - 1);
        }
        if (w.length() > 3 && w.endsWith("e")) {
            w = w.substring(0, w.length() - 1);
        } else if (w.length() > 3 && w.endsWith("y")) {
            w = w.substring(0, w.length() - 1) + "i";
        }
        // "added" -> "add" but "stopped" -> "stopp": collapse a doubled final consonant unless
        // the word is short enough that the double letter is the word itself ("add", "all").
        if (w.length() > 4 && w.charAt(w.length() - 1) == w.charAt(w.length() - 2)
                && "bdgmnprt".indexOf(w.charAt(w.length() - 1)) >= 0) {
            w = w.substring(0, w.length() - 1);
        }
        return w;
    }
}
