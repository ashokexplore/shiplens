package io.github.ashokexplore.shiplens.shared.domain;

/** Standard analysis windows (FR3). */
public enum WindowType {
    LAST_30_DAYS(30), LAST_60_DAYS(60), LAST_90_DAYS(90), LAST_180_DAYS(180), LAST_365_DAYS(365), CUSTOM(0);

    private final int days;

    WindowType(int days) {
        this.days = days;
    }

    /** Length in days; 0 for CUSTOM, whose dates are supplied by the caller. */
    public int days() {
        return days;
    }

    public boolean isStandard() {
        return this != CUSTOM;
    }
}
