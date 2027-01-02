package com.salarytracker.report;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportPeriodStartTest {
    @Test
    void computesWeekMondayAndMonthFirstDayWithoutDatabaseAccess() {
        assertEquals(LocalDate.of(2026, 12, 28),
                ReportService.periodStart("WEEK", LocalDate.of(2027, 1, 1)));
        assertEquals(LocalDate.of(2026, 12, 28),
                ReportService.periodStart("WEEK", LocalDate.of(2026, 12, 28)));
        assertEquals(LocalDate.of(2027, 1, 1),
                ReportService.periodStart("MONTH", LocalDate.of(2027, 1, 19)));
        assertEquals(LocalDate.of(2026, 2, 1),
                ReportService.periodStart("month", LocalDate.of(2026, 2, 28)));
    }
}
