package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FacePunchVerificationCoordinatorTest {
    private static final long EMPLOYEE = 42L;
    private static final String TOKEN = "z".repeat(43);
    private static final String MODEL = "a".repeat(64);

    @Mock FacePunchChallengeService challenges;
    @Mock FaceEnrollmentRepository enrollments;
    @Mock FaceRecognitionEngine engine;
    @Mock FaceLivenessVerifier liveness;

    private BiometricTemplateCipher cipher;
    private FacePunchVerificationCoordinator coordinator;
    private byte[] cameraFrame;

    @BeforeEach void setup() {
        byte[] key = new byte[32];
        Arrays.fill(key, (byte) 7); // Synthetic TEST-ONLY secret, never deployed.
        cipher = new BiometricTemplateCipher(Base64.getEncoder().encodeToString(key));
        Arrays.fill(key, (byte) 0);
        coordinator = new FacePunchVerificationCoordinator(challenges, enrollments, cipher,
                engine, liveness, MODEL);
        cameraFrame = new byte[300];
        cameraFrame[0] = (byte) 0xff;
        cameraFrame[1] = (byte) 0xd8;
    }

    private void validChallengeAndEnrollment() {
        when(challenges.consumeForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN, TOKEN)).thenReturn(true);
        float[] vector = new float[128];
        vector[0] = 1f;
        byte[] template = SFaceEmbeddingCodec.encode(vector);
        byte[] encrypted = cipher.seal(EMPLOYEE, template);
        Arrays.fill(template, (byte) 0);
        when(enrollments.findByEmployeeId(EMPLOYEE)).thenReturn(Optional.of(new FaceEnrollment(
                EMPLOYEE, encrypted, MODEL, "face-policy-v1", Instant.parse("2026-11-03T09:00:00Z"))));
        Arrays.fill(encrypted, (byte) 0);
    }

    @Test void identityMismatchNeverCallsDependencies() {
        assertThrows(SecurityException.class, () -> coordinator.verifyForSelf(12L, EMPLOYEE,
                FacePunchAction.PUNCH_IN, TOKEN, cameraFrame));
        verifyNoInteractions(challenges, enrollments, engine, liveness);
    }

    @Test void invalidTokenOrImageNeverConsumesChallenge() {
        assertFalse(coordinator.verifyForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN,
                "forged", cameraFrame));
        assertFalse(coordinator.verifyForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN,
                TOKEN, new byte[1]));
        verifyNoInteractions(challenges, enrollments, engine, liveness);
    }

    @Test void expiredOrReplayedChallengeFailsBeforeFaceProcessing() {
        when(challenges.consumeForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN, TOKEN))
                .thenReturn(false);
        assertFalse(coordinator.verifyForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN,
                TOKEN, cameraFrame));
        verifyNoInteractions(enrollments, engine, liveness);
    }

    @Test void missingEnrollmentFailsAfterChallengeIsSpent() {
        when(challenges.consumeForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN, TOKEN)).thenReturn(true);
        when(enrollments.findByEmployeeId(EMPLOYEE)).thenReturn(Optional.empty());
        assertFalse(coordinator.verifyForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN,
                TOKEN, cameraFrame));
        verifyNoInteractions(engine, liveness);
    }

    @Test void livenessFailClosedPreventsTemplateDecryptionAndMatching() {
        validChallengeAndEnrollment();
        assertFalse(coordinator.verifyForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN,
                TOKEN, cameraFrame));
        verify(liveness).verifyForChallenge(EMPLOYEE, FacePunchAction.PUNCH_IN,
                TOKEN, cameraFrame);
        verifyNoInteractions(engine);
    }

    @Test void faceMatchWithoutEngineLivenessNeverSucceeds() {
        validChallengeAndEnrollment();
        when(liveness.verifyForChallenge(EMPLOYEE, FacePunchAction.PUNCH_IN, TOKEN, cameraFrame))
                .thenReturn(true); // Simulated test double, NOT a real PAD.
        when(engine.verify(any(byte[].class), same(cameraFrame)))
                .thenReturn(new FaceRecognitionResult(true, false, "LIVENESS_NOT_IMPLEMENTED"));
        assertFalse(coordinator.verifyForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN,
                TOKEN, cameraFrame));
    }

    @Test void onlyFullyTrustedTestDoublesCanCompleteThePipeline() {
        validChallengeAndEnrollment();
        when(liveness.verifyForChallenge(EMPLOYEE, FacePunchAction.PUNCH_IN, TOKEN, cameraFrame))
                .thenReturn(true); // Fake controlled by this test, NOT a production PAD.
        when(engine.verify(any(byte[].class), same(cameraFrame)))
                .thenReturn(new FaceRecognitionResult(true, true, "SYNTHETIC_TEST"));
        assertTrue(coordinator.verifyForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN,
                TOKEN, cameraFrame));
        ArgumentCaptor<byte[]> decrypted = ArgumentCaptor.forClass(byte[].class);
        verify(engine).verify(decrypted.capture(), same(cameraFrame));
        assertArrayEquals(new byte[516], decrypted.getValue(),
                "Decrypted biometric template must be wiped after inference");
    }

    @Test void tamperedEncryptedTemplateFailsClosed() {
        when(challenges.consumeForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN, TOKEN)).thenReturn(true);
        byte[] bogus = new byte[548];
        when(enrollments.findByEmployeeId(EMPLOYEE)).thenReturn(Optional.of(new FaceEnrollment(
                EMPLOYEE, bogus, MODEL, "face-policy-v1", Instant.now())));
        when(liveness.verifyForChallenge(EMPLOYEE, FacePunchAction.PUNCH_IN, TOKEN, cameraFrame))
                .thenReturn(true);
        assertFalse(coordinator.verifyForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN,
                TOKEN, cameraFrame));
        verifyNoInteractions(engine);
    }

    @Test void modelFingerprintMismatchFailsBeforeLiveness() {
        when(challenges.consumeForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN, TOKEN)).thenReturn(true);
        when(enrollments.findByEmployeeId(EMPLOYEE)).thenReturn(Optional.of(new FaceEnrollment(
                EMPLOYEE, new byte[548], "b".repeat(64), "face-policy-v1", Instant.now())));
        assertFalse(coordinator.verifyForSelf(42L, EMPLOYEE, FacePunchAction.PUNCH_IN,
                TOKEN, cameraFrame));
        verifyNoInteractions(engine, liveness);
    }
}