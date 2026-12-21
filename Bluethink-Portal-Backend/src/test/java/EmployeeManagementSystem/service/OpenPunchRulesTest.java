package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.Attendance;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OpenPunchRulesTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 22, 1, 54);

    private static Attendance punchedIn(LocalDateTime checkIn) {
        Attendance record = new Attendance();
        record.setDate(checkIn.toLocalDate());
        record.setCheckInTime(checkIn);
        return record;
    }

    @Test void punchOutAfterMidnightClosesYesterdaysPunch() {
        Attendance yesterday = punchedIn(LocalDateTime.of(2026, 12, 21, 14, 3));
        Attendance open = OpenPunchRules.find(List.of(yesterday), NOW).orElseThrow();
        OpenPunchRules.close(open, NOW);
        assertSame(yesterday, open);
        assertEquals(LocalDate.of(2026, 12, 21), open.getDate());
        assertEquals(LocalTime.of(1, 54), open.getCheckOutTime());
        assertEquals(NOW, open.getCheckOutDateTime());
        assertEquals(11.85, open.getWorkingHours(), 0.001);
    }

    @Test void normalDayShiftStillWorks() {
        LocalDateTime evening = LocalDateTime.of(2026, 12, 22, 19, 0);
        Attendance today = punchedIn(LocalDateTime.of(2026, 12, 22, 10, 0));
        OpenPunchRules.close(OpenPunchRules.find(List.of(today), evening).orElseThrow(), evening);
        assertEquals(9.0, today.getWorkingHours(), 0.001);
    }

    @Test void forgottenPunchOutIsNotCreditedTheNextMorning() {
        Attendance forgotten = punchedIn(LocalDateTime.of(2026, 12, 21, 10, 0));
        assertTrue(OpenPunchRules.find(List.of(forgotten), LocalDateTime.of(2026, 12, 22, 9, 30)).isEmpty());
    }

    @Test void aLongShiftWithinOneDateCanStillBeClosed() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 22, 0, 30);
        assertTrue(WorkSessionRules.current(start, start.plusHours(18)));
        assertFalse(WorkSessionRules.current(start, start.minusMinutes(1)));
        assertFalse(WorkSessionRules.current(null, start));
    }

    @Test void closedExpiredAndOldPunchesAreIgnored() {
        Attendance closed = punchedIn(NOW.minusHours(10));
        OpenPunchRules.close(closed, NOW.minusHours(2));
        Attendance expired = punchedIn(NOW.minusHours(20));
        expired.setWorkingHours(0.0);
        Attendance old = punchedIn(NOW.minusHours(16));
        assertTrue(OpenPunchRules.find(List.of(closed, expired, old), NOW).isEmpty());
        assertTrue(OpenPunchRules.find(List.of(), NOW).isEmpty());
    }

    @Test void theLatestOpenPunchIsUsed() {
        Attendance first = punchedIn(NOW.minusHours(9));
        Attendance latest = punchedIn(NOW.minusHours(1));
        assertSame(latest, OpenPunchRules.find(List.of(first, latest), NOW).orElseThrow());
    }
}
