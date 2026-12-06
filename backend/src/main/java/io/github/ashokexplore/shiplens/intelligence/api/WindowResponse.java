package io.github.ashokexplore.shiplens.intelligence.api;

import io.github.ashokexplore.shiplens.shared.domain.AnalysisWindow;
import io.github.ashokexplore.shiplens.shared.domain.WindowType;
import java.time.LocalDate;

/** The period a response covers. */
public record WindowResponse(WindowType type, LocalDate start, LocalDate end) {

    static WindowResponse from(AnalysisWindow window) {
        return new WindowResponse(window.getType(), window.getStart(), window.getEnd());
    }
}
