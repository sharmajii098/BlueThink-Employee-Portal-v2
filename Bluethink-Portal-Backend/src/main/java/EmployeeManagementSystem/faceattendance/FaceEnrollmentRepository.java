package EmployeeManagementSystem.faceattendance;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

/** Face registrations. HR lists and approves them; the punch guard checks approval. */
public interface FaceEnrollmentRepository extends JpaRepository<FaceEnrollment, Long> {
    boolean existsByEmployeeId(Long employeeId);
    Optional<FaceEnrollment> findByEmployeeId(Long employeeId);
    boolean existsByEmployeeIdAndApprovedAtIsNotNull(Long employeeId);
    List<FaceEnrollment> findAllByOrderByEnrolledAtDesc();
}
