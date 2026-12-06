package io.github.ashokexplore.shiplens.analytics.application;

import io.github.ashokexplore.shiplens.shared.domain.AnalysisWindow;
import io.github.ashokexplore.shiplens.shared.domain.WindowType;
import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Turns a requested time window (FR3) into concrete dates. Standard windows end today (UTC)
 * and include it; a custom window needs both dates. Days are UTC calendar days.
 */
@Component
public class AnalysisWindows {

    static final int MAX_CUSTOM_DAYS = 3660;

    private final Clock clock;

    public AnalysisWindows(Clock clock) {
        this.clock = clock;
    }

    /** @param type null means the default, the last 90 days */
    public AnalysisWindow resolve(WindowType type, LocalDate from, LocalDate to) {
        WindowType effective = type != null ? type : (from != null || to != null ? WindowType.CUSTOM : WindowType.LAST_90_DAYS);
        if (effective != WindowType.CUSTOM) {
            if (from != null || to != null) {
                throw new InvalidRequestException("'from' and 'to' are only allowed with window=CUSTOM.");
            }
            return AnalysisWindow.ending(effective, today());
        }
        if (from == null || to == null) {
            throw new InvalidRequestException("A custom window needs both 'from' and 'to' (yyyy-MM-dd).");
        }
        if (to.isBefore(from)) {
            throw new InvalidRequestException("'to' must not be before 'from'.");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_CUSTOM_DAYS) {
            throw new InvalidRequestException("A custom window may span at most " + MAX_CUSTOM_DAYS + " days.");
        }
        return AnalysisWindow.custom(from, to);
    }

    /** The five standard windows ending today, shortest first. */
    public List<AnalysisWindow> standardWindows() {
        LocalDate today = today();
        return Arrays.stream(WindowType.values()).filter(WindowType::isStandard)
                .map(type -> AnalysisWindow.ending(type, today)).toList();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
