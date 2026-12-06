package io.github.ashokexplore.shiplens.analytics.domain;

/** Engineering effort categories (FR4). UNCATEGORIZED holds commits that match no rule. */
public enum EffortCategory {
    FEATURE, BUG_FIX, SECURITY, REFACTORING, TECHNICAL_DEBT, PERFORMANCE, INFRASTRUCTURE, DOCUMENTATION, TESTING, UNCATEGORIZED
}
