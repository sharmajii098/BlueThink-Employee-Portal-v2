package EmployeeManagementSystem.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class AiInsightsRulesTest {
    @Test void leaveDaysCountOnlyWorkingDaysInsideTheWindow() {
        LocalDate from = LocalDate.of(2026, 12, 1), to = LocalDate.of(2026, 12, 31);
        // Fri 25 Dec to Mon 28 Dec: Friday and Monday only.
        assertEquals(2, AiInsightsService.leaveDaysWithin(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 28), "FULL_DAY", from, to));
        assertEquals(0.5, AiInsightsService.leaveDaysWithin(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 2), "FIRST_HALF", from, to));
        // Starts before the window: only the days inside count.
        assertEquals(1, AiInsightsService.leaveDaysWithin(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 1), "FULL_DAY", from, to));
        assertEquals(0, AiInsightsService.leaveDaysWithin(LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 5), "FULL_DAY", from, to));
    }

    @Test void aWeekdayIsNamedOnlyWhenItHoldsAtLeastHalfOfTheLateDays() {
        // 7, 14 and 21 December 2026 are Mondays; 9 December is a Wednesday.
        assertEquals(Optional.of("Mostly on Monday (3 of 4)"), AiInsightsService.weekdayPattern(List.of(
                LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 9))));
        assertEquals(Optional.empty(), AiInsightsService.weekdayPattern(List.of(
                LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 9))));
    }

    @Test void numbersAreShownPlainly() {
        assertEquals("12", AiInsightsService.fmt(12.0));
        assertEquals("7.5", AiInsightsService.fmt(7.5));
    }
}
