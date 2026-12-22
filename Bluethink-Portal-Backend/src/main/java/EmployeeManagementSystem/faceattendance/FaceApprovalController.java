package EmployeeManagementSystem.faceattendance;

import EmployeeManagementSystem.entity.Employee;
import EmployeeManagementSystem.repository.EmployeeRepository;
import EmployeeManagementSystem.service.PortalActor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HR or Admin confirms that a face registration really belongs to the employee before the face
 * check becomes required for them. Nobody can approve their own registration. Rejecting deletes
 * the registration, so the employee registers again. The face pattern itself is never shown.
 */
@RestController
@RequestMapping("/api/face-attendance/registrations")
public class FaceApprovalController {
    private final FaceEnrollmentRepository enrollments;
    private final EmployeeRepository employees;
    private final PortalActor actor;

    public FaceApprovalController(FaceEnrollmentRepository enrollments, EmployeeRepository employees, PortalActor actor) {
        this.enrollments = enrollments;
        this.employees = employees;
        this.actor = actor;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        actor.hr();
        return enrollments.findAllByOrderByEnrolledAtDesc().stream().map(this::view).toList();
    }

    @PostMapping("/{id}/approve")
    @Transactional
    public Map<String, Object> approve(@PathVariable Long id) {
        actor.hr();
        FaceEnrollment enrollment = find(id);
        refuseOwn(enrollment);
        if (!enrollment.isApproved()) {
            enrollment.approve(actor.id(), Instant.now());
            enrollments.save(enrollment);
        }
        return view(enrollment);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public Map<String, Object> reject(@PathVariable Long id) {
        actor.hr();
        FaceEnrollment enrollment = find(id);
        refuseOwn(enrollment);
        enrollments.delete(enrollment);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("status", "REJECTED");
        return out;
    }

    private FaceEnrollment find(Long id) {
        return enrollments.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Face registration not found."));
    }

    private void refuseOwn(FaceEnrollment enrollment) {
        Long own = employees.findByRegisterEmployee_UserId(actor.id()).map(Employee::getId).orElse(null);
        if (own != null && own.equals(enrollment.getEmployeeId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Another HR or Admin person must approve your own face registration.");
        }
    }

    private Map<String, Object> view(FaceEnrollment e) {
        Employee employee = employees.findById(e.getEmployeeId()).orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", e.getId());
        out.put("employeeId", e.getEmployeeId());
        out.put("employeeCode", employee != null && employee.getRegisterEmployee() != null ? employee.getRegisterEmployee().getUserId() : null);
        out.put("name", employee == null ? null : name(employee));
        out.put("department", employee != null && employee.getDepartment() != null ? employee.getDepartment().getDepartmentName() : null);
        out.put("registeredAt", e.getEnrolledAt());
        out.put("status", e.isApproved() ? "APPROVED" : "WAITING");
        out.put("approvedBy", e.getApprovedBy());
        out.put("approvedAt", e.getApprovedAt());
        return out;
    }

    private static String name(Employee employee) {
        if (employee.getFullName() != null && !employee.getFullName().isBlank()) return employee.getFullName();
        String first = employee.getFirstName() == null ? "" : employee.getFirstName();
        String last = employee.getLastName() == null ? "" : employee.getLastName();
        return (first + " " + last).trim();
    }
}
