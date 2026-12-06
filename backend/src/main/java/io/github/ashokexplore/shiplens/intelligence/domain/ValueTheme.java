package io.github.ashokexplore.shiplens.intelligence.domain;

import io.github.ashokexplore.shiplens.analytics.domain.EffortCategory;

/**
 * The business-facing themes the delivery showcase groups engineering effort into. Each effort
 * category belongs to exactly one theme. The benefit text states what work of that kind is for;
 * it is fixed wording, not a measured outcome.
 */
public enum ValueTheme {

    NEW_CAPABILITIES("New and improved features",
            "gives customers and colleagues new capabilities and grows what the application does for the business",
            "Delivers new capabilities to customers and colleagues, growing what the application does for the business."),
    SECURITY("Security and compliance",
            "protects customer data and keeps the application aligned with security and compliance expectations",
            "Protects customer data and keeps the application aligned with security and compliance expectations."),
    MODERNIZATION("Modernization",
            "keeps the platform current and simpler to change, so future capabilities reach the business faster "
                    + "and at lower cost",
            "Keeps the platform current and simpler to change, so future capabilities reach the business faster and at lower cost."),
    PERFORMANCE("Speed and scale",
            "makes the application faster and ready for more volume, improving the experience for every user",
            "Makes the application faster and ready for more volume, improving the experience for every user."),
    QUALITY("Quality and reliability",
            "strengthens stability and test coverage, giving users a dependable service",
            "Strengthens stability and test coverage, giving users a dependable service."),
    KNOWLEDGE("Documentation and knowledge",
            "makes the application easier to support, to onboard to and to hand over",
            "Makes the application easier to support, to onboard to and to hand over."),
    OTHER("Application enhancements",
            "improves how the application works for the people who rely on it",
            "Enhancements to how the application works for the people who rely on it.");

    private final String title;
    private final String outcome;
    private final String benefit;

    ValueTheme(String title, String outcome, String benefit) {
        this.title = title;
        this.outcome = outcome;
        this.benefit = benefit;
    }

    /** What work of this kind does, worded to follow "this deployment". */
    public String outcome() {
        return outcome;
    }

    public String title() {
        return title;
    }

    public String benefit() {
        return benefit;
    }

    /** Themes whose individual changes are named as highlights. */
    public boolean headline() {
        return this == NEW_CAPABILITIES || this == SECURITY || this == MODERNIZATION || this == PERFORMANCE;
    }

    public static ValueTheme of(EffortCategory category) {
        return switch (category) {
            case FEATURE -> NEW_CAPABILITIES;
            case SECURITY -> SECURITY;
            case REFACTORING, TECHNICAL_DEBT, INFRASTRUCTURE -> MODERNIZATION;
            case PERFORMANCE -> PERFORMANCE;
            case BUG_FIX, TESTING -> QUALITY;
            case DOCUMENTATION -> KNOWLEDGE;
            case UNCATEGORIZED -> OTHER;
        };
    }
}
