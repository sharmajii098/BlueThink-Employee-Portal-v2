package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UnavailableFaceRecognitionEngineTest {
    @Test
    void neverAcceptsAnUnconfiguredEngine() {
        FaceRecognitionEngine engine = new UnavailableFaceRecognitionEngine();
        FaceRecognitionResult result = engine.verify(new byte[0], new byte[0]);
        assertFalse(result.matched());
        assertFalse(result.livenessPassed());
        assertFalse(result.acceptedByEngine());
        assertEquals("ENGINE_NOT_CONFIGURED", result.code());
    }

    @Test
    void faceMatchAloneIsNeverEnough() {
        FaceRecognitionResult result = new FaceRecognitionResult(true, false, "LIVENESS_FAILED");
        assertFalse(result.acceptedByEngine());
    }
}