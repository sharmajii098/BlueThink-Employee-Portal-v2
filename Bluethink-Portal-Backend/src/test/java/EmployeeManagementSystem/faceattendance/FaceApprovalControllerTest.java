package EmployeeManagementSystem.faceattendance;

import EmployeeManagementSystem.entity.Employee;
import EmployeeManagementSystem.repository.EmployeeRepository;
import EmployeeManagementSystem.service.PortalActor;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FaceApprovalControllerTest {
    private final FaceEnrollmentRepository enrollments = mock(FaceEnrollmentRepository.class);
    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final PortalActor actor = mock(PortalActor.class);
    private final FaceApprovalController controller = new FaceApprovalController(enrollments, employees, actor);

    private FaceEnrollment registrationOf(long employeeId) {
        FaceEnrollment e = new FaceEnrollment(employeeId, new byte[]{1}, "0".repeat(64), "2026-12-v1", Instant.now());
        when(enrollments.findById(9L)).thenReturn(Optional.of(e));
        return e;
    }

    private void signedInAs(String user, long employeeId) {
        Employee employee = new Employee();
        employee.setId(employeeId);
        when(actor.id()).thenReturn(user);
        when(employees.findByRegisterEmployee_UserId(user)).thenReturn(Optional.of(employee));
    }

    @Test void hrApprovesSomeoneElsesRegistration() {
        FaceEnrollment e = registrationOf(4L);
        signedInAs("EMP0002", 2L);
        Map<String, Object> out = controller.approve(9L);
        assertEquals("APPROVED", out.get("status"));
        assertTrue(e.isApproved());
        assertEquals("EMP0002", e.getApprovedBy());
        verify(enrollments).save(e);
    }

    @Test void nobodyApprovesOrRejectsTheirOwnRegistration() {
        FaceEnrollment e = registrationOf(2L);
        signedInAs("EMP0002", 2L);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () -> controller.approve(9L)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () -> controller.reject(9L)).getStatusCode());
        assertFalse(e.isApproved());
        verify(enrollments, never()).save(any());
        verify(enrollments, never()).delete(any());
    }

    @Test void employeesAndManagersCannotApprove() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "HR or Admin permission required")).when(actor).hr();
        assertThrows(ResponseStatusException.class, () -> controller.approve(9L));
        assertThrows(ResponseStatusException.class, controller::list);
        verifyNoInteractions(enrollments);
    }

    @Test void rejectingDeletesTheRegistration() {
        FaceEnrollment e = registrationOf(4L);
        signedInAs("EMP0002", 2L);
        assertEquals("REJECTED", controller.reject(9L).get("status"));
        verify(enrollments).delete(e);
    }
}
