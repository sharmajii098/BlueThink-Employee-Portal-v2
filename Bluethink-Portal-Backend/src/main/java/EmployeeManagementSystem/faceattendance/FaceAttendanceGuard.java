package EmployeeManagementSystem.faceattendance;

import EmployeeManagementSystem.entity.Employee;
import EmployeeManagementSystem.repository.EmployeeRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.function.Supplier;

/**
 * Runs first in both punch endpoints. Switched off by default, which keeps normal punching.
 * When switched on, an employee whose face registration HR has approved must punch with the face
 * check; the plain Punch In / Punch Out buttons are refused for them. Everyone else punches normally
 * during roll-out, and anyone whose camera fails uses an attendance correction.
 */
@Component
public final class FaceAttendanceGuard {
    private static final ThreadLocal<Boolean> VERIFIED = new ThreadLocal<>();

    private final boolean enabled;
    private final ObjectProvider<FaceEnrollmentRepository> enrollments;
    private final ObjectProvider<EmployeeRepository> employees;

    @Autowired
    public FaceAttendanceGuard(@Value("${bluethink.face-attendance.enabled:false}") boolean enabled,
                               ObjectProvider<FaceEnrollmentRepository> enrollments,
                               ObjectProvider<EmployeeRepository> employees) {
        this.enabled = enabled;
        this.enrollments = enrollments;
        this.employees = employees;
    }

    /** For tests: no repositories, so an enabled guard fails closed. */
    public FaceAttendanceGuard(boolean enabled) {
        this(enabled, null, null);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void requireVerifiedPunchOrAuthorizedFallback() {
        if (!enabled || Boolean.TRUE.equals(VERIFIED.get())) return;
        Long employeeId = currentEmployeeId();
        if (employeeId == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Face attendance is switched on but cannot check your registration. Ask HR for an attendance correction.");
        }
        if (faceRequiredFor(employeeId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Use Punch with face. If your camera does not work, request an attendance correction.");
        }
    }

    /** True when face punching is switched on and HR has approved this employee's face registration. */
    public boolean faceRequiredFor(long employeeId) {
        if (!enabled) return false;
        FaceEnrollmentRepository repository = enrollments == null ? null : enrollments.getIfAvailable();
        if (repository == null) return true;
        return repository.existsByEmployeeIdAndApprovedAtIsNotNull(employeeId);
    }

    /** Runs a punch that has just passed the face check on this request thread. */
    public <T> T runVerified(Supplier<T> punch) {
        VERIFIED.set(Boolean.TRUE);
        try {
            return punch.get();
        } finally {
            VERIFIED.remove();
        }
    }

    private Long currentEmployeeId() {
        EmployeeRepository repository = employees == null ? null : employees.getIfAvailable();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (repository == null || auth == null || auth.getName() == null) return null;
        return repository.findByRegisterEmployee_UserId(auth.getName()).map(Employee::getId).orElse(null);
    }
}
