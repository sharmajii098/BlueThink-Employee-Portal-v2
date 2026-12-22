package EmployeeManagementSystem.faceattendance;

import EmployeeManagementSystem.entity.Employee;
import EmployeeManagementSystem.repository.EmployeeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FaceAttendanceGuardPolicyTest {
    private final FaceEnrollmentRepository enrollments = mock(FaceEnrollmentRepository.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);

    @SuppressWarnings("unchecked")
    private FaceAttendanceGuard guard(boolean enabled) {
        ObjectProvider<FaceEnrollmentRepository> e = mock(ObjectProvider.class);
        ObjectProvider<EmployeeRepository> p = mock(ObjectProvider.class);
        when(e.getIfAvailable()).thenReturn(enrollments);
        when(p.getIfAvailable()).thenReturn(employees);
        return new FaceAttendanceGuard(enabled, e, p);
    }

    private void signedInAs(String user, long employeeId) {
        Employee employee = mock(Employee.class);
        when(employee.getId()).thenReturn(employeeId);
        when(employees.findByRegisterEmployee_UserId(user)).thenReturn(Optional.of(employee));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void approvedEmployeeMustUseTheFaceCheck() {
        signedInAs("EMP0004", 4L);
        when(enrollments.existsByEmployeeIdAndApprovedAtIsNotNull(4L)).thenReturn(true);
        ResponseStatusException error = assertThrows(ResponseStatusException.class, guard(true)::requireVerifiedPunchOrAuthorizedFallback);
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test void employeeWithoutAnApprovedFacePunchesNormally() {
        signedInAs("EMP0005", 5L);
        when(enrollments.existsByEmployeeIdAndApprovedAtIsNotNull(5L)).thenReturn(false);
        assertDoesNotThrow(guard(true)::requireVerifiedPunchOrAuthorizedFallback);
    }

    @Test void aPunchThatPassedTheFaceCheckGoesThroughOnlyInsideTheVerifiedCall() {
        signedInAs("EMP0004", 4L);
        when(enrollments.existsByEmployeeIdAndApprovedAtIsNotNull(4L)).thenReturn(true);
        FaceAttendanceGuard guard = guard(true);
        assertEquals("ok", guard.runVerified(() -> { guard.requireVerifiedPunchOrAuthorizedFallback(); return "ok"; }));
        assertThrows(ResponseStatusException.class, guard::requireVerifiedPunchOrAuthorizedFallback);
    }

    @Test void switchedOffNeverAsksForAFace() {
        signedInAs("EMP0004", 4L);
        when(enrollments.existsByEmployeeIdAndApprovedAtIsNotNull(4L)).thenReturn(true);
        assertFalse(guard(false).faceRequiredFor(4L));
        assertDoesNotThrow(guard(false)::requireVerifiedPunchOrAuthorizedFallback);
    }
}
