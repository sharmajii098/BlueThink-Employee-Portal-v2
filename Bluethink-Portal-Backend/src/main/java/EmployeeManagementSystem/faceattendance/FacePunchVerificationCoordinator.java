package EmployeeManagementSystem.faceattendance;

import java.util.Arrays;
import java.util.Objects;

/**
 * INTERNAL PROTOTYPE COORDINATOR. Not a Spring bean, not an HTTP endpoint,
 * and NOT connected to the attendance guard. The supplied production-capable
 * engine and PAD implementations cannot grant positive verification yet.
 *
 * A challenge is consumed FIRST and remains spent on every failed attempt.
 * A caller must bind authenticated identity on the server, never via request JSON.
 * Even a verified result here is NOT authorization to write attendance.
 * Real DB atomicity, rate limits, model fingerprint pinning, PAD evaluation,
 * transaction boundaries and privacy review remain required before a pilot.
 */
public final class FacePunchVerificationCoordinator {
    private static final int MIN_IMAGE_BYTES = 100;
    private static final int MAX_IMAGE_BYTES = 3 * 1024 * 1024;
    private static final String TOKEN_PATTERN = "[A-Za-z0-9_-]{43}";
    private static final String MODEL_HASH_PATTERN = "[a-f0-9]{64}";

    private final FacePunchChallengeService challenges;
    private final FaceEnrollmentRepository enrollments;
    private final BiometricTemplateCipher cipher;
    private final FaceRecognitionEngine engine;
    private final FaceLivenessVerifier liveness;
    private final String trustedModelSha256;

    public FacePunchVerificationCoordinator(FacePunchChallengeService challenges,
                                            FaceEnrollmentRepository enrollments,
                                            BiometricTemplateCipher cipher,
                                            FaceRecognitionEngine engine,
                                            FaceLivenessVerifier liveness,
                                            String trustedModelSha256) {
        this.challenges = Objects.requireNonNull(challenges);
        this.enrollments = Objects.requireNonNull(enrollments);
        this.cipher = Objects.requireNonNull(cipher);
        this.engine = Objects.requireNonNull(engine);
        this.liveness = Objects.requireNonNull(liveness);
        if (trustedModelSha256 == null || !trustedModelSha256.matches(MODEL_HASH_PATTERN)) {
            throw new IllegalArgumentException("TRUSTED_FACE_MODEL_SHA256_REQUIRED");
        }
        this.trustedModelSha256 = trustedModelSha256;
    }

    /** A prototype verification result, NOT a permit to call the punch API. */
    public boolean verifyForSelf(Long authenticatedEmployeeId, long targetEmployeeId,
                                 FacePunchAction action, String challengeToken,
                                 byte[] cameraFrame) {
        // Do not absorb authz errors into a generic denial. No collaborator touched.
        if (authenticatedEmployeeId == null || targetEmployeeId <= 0 ||
            authenticatedEmployeeId.longValue() != targetEmployeeId) {
            throw new SecurityException("FACE_EMPLOYEE_IDENTITY_MISMATCH");
        }
        Objects.requireNonNull(action, "action");
        if (challengeToken == null || !challengeToken.matches(TOKEN_PATTERN) ||
            !isSupportedFrame(cameraFrame)) return false;

        // Single-use token must be atomically marked consumed in the DB first.
        // A biometric match must never compensate for a missing/expired/reused token.
        boolean consumed;
        try {
            consumed = challenges.consumeForSelf(authenticatedEmployeeId,
                    targetEmployeeId, action, challengeToken);
        } catch (RuntimeException e) {
            return false; // DB errors fail closed; do not log the challenge.
        }
        if (!consumed) return false;

        byte[] encryptedCopy = null;
        byte[] plaintextTemplate = null;
        try {
            FaceEnrollment enrollment = enrollments.findByEmployeeId(targetEmployeeId).orElse(null);
            if (enrollment == null || enrollment.getEmployeeId() == null ||
                enrollment.getEmployeeId().longValue() != targetEmployeeId ||
                !trustedModelSha256.equals(enrollment.getModelSha256()) ||
                enrollment.getPolicyVersion() == null || enrollment.getPolicyVersion().isBlank()) {
                return false;
            }
            // No PAD is implemented: the shipped UnavailableFaceLivenessVerifier denies.
            // Never accept liveness=true supplied by the browser or request payload.
            if (!liveness.verifyForChallenge(targetEmployeeId, action,
                    challengeToken, cameraFrame)) return false;
            encryptedCopy = enrollment.getEncryptedTemplate();
            plaintextTemplate = cipher.open(targetEmployeeId, encryptedCopy);
            FaceRecognitionResult result = engine.verify(plaintextTemplate, cameraFrame);
            // Defense in depth: even a positive face match alone cannot approve.
            return result != null && result.acceptedByEngine();
        } catch (RuntimeException invalidCaptureOrData) {
            // Deliberately generic response, without exposing key/model/PAD internals.
            return false;
        } finally {
            if (plaintextTemplate != null) Arrays.fill(plaintextTemplate, (byte) 0);
            if (encryptedCopy != null) Arrays.fill(encryptedCopy, (byte) 0);
        }
    }

    private static boolean isSupportedFrame(byte[] bytes) {
        if (bytes == null || bytes.length < MIN_IMAGE_BYTES || bytes.length > MAX_IMAGE_BYTES) return false;
        boolean jpeg = (bytes[0] & 255) == 255 && (bytes[1] & 255) == 216;
        boolean png = (bytes[0] & 255) == 137 && bytes[1] == 'P' &&
                      bytes[2] == 'N' && bytes[3] == 'G';
        return jpeg || png;
    }
}