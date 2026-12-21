package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class FaceAttendanceGuardTest {
    @Test
    void disabledByDefaultDoesNotBlockExistingPunchWorkflow() {
        FaceAttendanceGuard guard = new FaceAttendanceGuard(false);
        assertFalse(guard.isEnabled());
        assertDoesNotThrow(guard::requireVerifiedPunchOrAuthorizedFallback);
    }

    @Test
    void enabledWithoutRealVerificationFailsClosed() {
        FaceAttendanceGuard guard = new FaceAttendanceGuard(true);
        assertTrue(guard.isEnabled());
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                guard::requireVerifiedPunchOrAuthorizedFallback);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }
}