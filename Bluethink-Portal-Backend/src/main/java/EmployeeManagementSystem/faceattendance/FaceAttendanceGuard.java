package EmployeeManagementSystem.faceattendance;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Development-only safety gate. Not wired into live attendance methods yet.
 * Disabled by default: existing attendance behavior remains unchanged.
 * If explicitly enabled prematurely, fail closed until real server-side
 * biometric and alternative-attendance authorization are implemented.
 */
@Component
public final class FaceAttendanceGuard {
    private final boolean enabled;

    public FaceAttendanceGuard(
            @Value("${bluethink.face-attendance.enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void requireVerifiedPunchOrAuthorizedFallback() {
        if (!enabled) {
            return;
        }
        throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Smart Face Attendance is not yet ready; use authorized HR attendance fallback");
    }
}