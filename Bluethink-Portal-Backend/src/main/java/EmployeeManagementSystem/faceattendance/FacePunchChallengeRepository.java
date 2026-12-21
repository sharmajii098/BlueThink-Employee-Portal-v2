package EmployeeManagementSystem.faceattendance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;

/**
 * Conditional UPDATE is atomic within a real relational database transaction:
 * a second consumer cannot update the already-consumed row.
 * Database concurrency behavior still requires isolated integration testing.
 */
public interface FacePunchChallengeRepository extends JpaRepository<FacePunchChallenge, Long> {
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        update FacePunchChallenge c
           set c.consumedAt = :now
         where c.tokenDigest = :digest
           and c.employeeId = :employeeId
           and c.action = :action
           and c.consumedAt is null
           and c.expiresAt > :now
        """)
    int consumeOnce(@Param("employeeId") Long employeeId,
                    @Param("action") FacePunchAction action,
                    @Param("digest") String digest,
                    @Param("now") Instant now);
}