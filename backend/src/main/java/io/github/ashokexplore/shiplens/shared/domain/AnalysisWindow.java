package io.github.ashokexplore.shiplens.shared.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Value object: the time window an analysis result was computed for (both dates inclusive). */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AnalysisWindow {

    @Enumerated(EnumType.STRING)
    @Column(name = "window_type", nullable = false, length = 20)
    private WindowType type;

    @Column(name = "window_start", nullable = false)
    private LocalDate start;

    @Column(name = "window_end", nullable = false)
    private LocalDate end;

    public AnalysisWindow(WindowType type, LocalDate start, LocalDate end) {
        if (type == null || start == null || end == null) {
            throw new IllegalArgumentException("Window type, start and end are required");
        }
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("Window end must not be before window start");
        }
        this.type = type;
        this.start = start;
        this.end = end;
    }

    /** A standard window of N days ending on (and including) {@code today}. */
    public static AnalysisWindow ending(WindowType type, LocalDate today) {
        if (type == WindowType.CUSTOM) {
            throw new IllegalArgumentException("A custom window needs explicit dates");
        }
        return new AnalysisWindow(type, today.minusDays(type.days() - 1L), today);
    }

    public static AnalysisWindow custom(LocalDate start, LocalDate end) {
        return new AnalysisWindow(WindowType.CUSTOM, start, end);
    }

    /** First instant inside the window (UTC). */
    public java.time.Instant startInstant() {
        return start.atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
    }

    /** First instant after the window (UTC); use with a strict "less than". */
    public java.time.Instant endExclusiveInstant() {
        return end.plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
    }

    /** The window of the same length immediately before this one. */
    public AnalysisWindow previous() {
        long length = java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1;
        return new AnalysisWindow(type, start.minusDays(length), start.minusDays(1));
    }
}
