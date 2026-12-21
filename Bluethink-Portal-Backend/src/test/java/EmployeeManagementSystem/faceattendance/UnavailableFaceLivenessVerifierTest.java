package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UnavailableFaceLivenessVerifierTest {
    @Test void unconfiguredLivenessRejectsEvenWithImageAndChallenge() {
        var verifier = new UnavailableFaceLivenessVerifier();
        assertFalse(verifier.verifyForChallenge(42L, FacePunchAction.PUNCH_IN,
                "A".repeat(43), new byte[200]));
        assertFalse(verifier.verifyForChallenge(42L, FacePunchAction.PUNCH_OUT,
                "B".repeat(43), null));
    }
}