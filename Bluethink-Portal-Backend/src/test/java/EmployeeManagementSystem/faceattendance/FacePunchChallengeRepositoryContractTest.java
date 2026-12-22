package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.lang.reflect.Method;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies the repository declaration; does NOT substitute for real DB race tests. */
class FacePunchChallengeRepositoryContractTest {
    @Test void conditionalUpdateMustCheckIdentityActionExpiryAndReplay() throws Exception {
        Method method = FacePunchChallengeRepository.class.getMethod("consumeOnce",
                Long.class, FacePunchAction.class, String.class, Instant.class);
        assertNotNull(method.getAnnotation(Modifying.class));
        Query annotation = method.getAnnotation(Query.class);
        assertNotNull(annotation);
        String query = annotation.value();
        assertTrue(query.contains("c.employeeId = :employeeId"));
        assertTrue(query.contains("c.action = :action"));
        assertTrue(query.contains("c.tokenDigest = :digest"));
        assertTrue(query.contains("c.consumedAt is null"));
        assertTrue(query.contains("c.expiresAt > :now"));
        assertTrue(query.contains("set c.consumedAt = :now"));
    }
}