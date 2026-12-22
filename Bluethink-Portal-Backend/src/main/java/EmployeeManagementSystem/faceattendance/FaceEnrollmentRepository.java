package EmployeeManagementSystem.faceattendance;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

/** Repository declared but not connected to a live database in Phase 14E. */
public interface FaceEnrollmentRepository extends JpaRepository<FaceEnrollment, Long> {
    boolean existsByEmployeeId(Long employeeId);
    Optional<FaceEnrollment> findByEmployeeId(Long employeeId);
}