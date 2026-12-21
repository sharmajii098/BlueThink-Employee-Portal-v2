package EmployeeManagementSystem.service;
import java.time.Duration;
import java.time.LocalDateTime;
/** Deterministic policy logic; unit-tested without Spring or a database. */
public final class WorkSessionRules {
    private WorkSessionRules() { }

    /** Longest shift that may still be closed by the employee on the next calendar day. */
    public static final int MAX_OVERNIGHT_HOURS = 16;

    /**
     * True while open work belongs to the current shift: it began today, or within the last
     * 16 hours. Older open work is a forgotten sign-off and must go through a correction,
     * otherwise closing it the next morning would credit the whole night.
     */
    public static boolean current(LocalDateTime start, LocalDateTime now) {
        return start != null && now != null && !start.isAfter(now)
                && (start.toLocalDate().equals(now.toLocalDate()) || start.isAfter(now.minusHours(MAX_OVERNIGHT_HOURS)));
    }
    public static boolean expired(LocalDateTime start, LocalDateTime now) {
        return start != null && now != null && !start.plusHours(24).isAfter(now);
    }
    public static long creditedMinutes(LocalDateTime start, LocalDateTime end, String status) {
        if ("AUTO_CLOSED_UNVERIFIED".equals(status) || start == null || end == null || end.isBefore(start)) return 0;
        return Math.max(0, Duration.between(start, end).toMinutes());
    }
    public static long remainingMinutes(long verifiedMinutes) { return Math.max(0, 540 - verifiedMinutes); }
}
