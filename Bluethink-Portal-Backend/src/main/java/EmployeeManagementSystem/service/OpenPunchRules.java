package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.Attendance;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;

/** Finds and closes the punch an employee is still working on, including past midnight. */
public final class OpenPunchRules {
    private OpenPunchRules() { }

    /** The latest punch-in of the current shift that has no punch-out and was not already expired. */
    public static Optional<Attendance> find(Collection<Attendance> records, LocalDateTime now) {
        return records.stream()
                .filter(record -> record.getCheckInTime() != null && record.getCheckOutTime() == null
                        && record.getWorkingHours() == null)
                .filter(record -> WorkSessionRules.current(record.getCheckInTime(), now))
                .max(Comparator.comparing(Attendance::getCheckInTime));
    }

    /** The record keeps the date of the punch-in; hours come from the full date and time. */
    public static void close(Attendance record, LocalDateTime now) {
        record.setCheckOutTime(now.toLocalTime());
        record.setCheckOutDateTime(now);
        record.setWorkingHours(Duration.between(record.getCheckInTime(), now).toMinutes() / 60.0);
    }
}
