package EmployeeManagementSystem.faceattendance;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

/**
 * INTERNAL ONLY, opt-in prototype service. No HTTP endpoints are provided.
 * Requires explicit employee identity binding and recorded policy agreement;
 * a real consent UX, alternate process, auditing, authorization review and
 * retention policy are STILL required before any human enrollment.
 */
@Service
@ConditionalOnProperty(prefix = "bluethink.face-attendance", name = "vault-enabled",
        havingValue = "true", matchIfMissing = false)
public class FaceEnrollmentVault {
    private final FaceEnrollmentRepository repository;
    private final BiometricTemplateCipher cipher;

    public FaceEnrollmentVault(FaceEnrollmentRepository repository,
                               @Value("${BLUETHINK_FACE_TEMPLATE_KEY_B64:}") String base64Key) {
        this.repository = Objects.requireNonNull(repository);
        this.cipher = new BiometricTemplateCipher(base64Key); // fail closed if missing
    }

    @Transactional
    public void enrollForSelf(Long authenticatedEmployeeId, long employeeId,
                              boolean policyAgreed, String policyVersion,
                              String trustedModelSha256, byte[] inMemoryTemplate) {
        requireSameEmployee(authenticatedEmployeeId, employeeId);
        if (!policyAgreed) throw new SecurityException("FACE_ENROLLMENT_REQUIRES_EXPLICIT_AGREEMENT");
        if (policyVersion == null || policyVersion.isBlank() || policyVersion.length() > 80) {
            throw new IllegalArgumentException("INVALID_POLICY_VERSION");
        }
        if (trustedModelSha256 == null || !trustedModelSha256.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("TRUSTED_MODEL_FINGERPRINT_REQUIRED");
        }
        if (repository.existsByEmployeeId(employeeId)) {
            throw new IllegalStateException("EMPLOYEE_ALREADY_ENROLLED");
        }
        byte[] sealed = cipher.seal(employeeId, inMemoryTemplate);
        try {
            FaceEnrollment enrollment = new FaceEnrollment(employeeId, sealed,
                    trustedModelSha256.toLowerCase(java.util.Locale.ROOT),
                    policyVersion, Instant.now());
            repository.save(enrollment);
        } finally { Arrays.fill(sealed, (byte) 0); }
    }

    @Transactional(readOnly = true)
    public boolean isEnrolledForSelf(Long authenticatedEmployeeId, long employeeId) {
        requireSameEmployee(authenticatedEmployeeId, employeeId);
        return repository.existsByEmployeeId(employeeId);
    }

    @Transactional(readOnly = true)
    public boolean isApprovedForSelf(Long authenticatedEmployeeId, long employeeId) {
        requireSameEmployee(authenticatedEmployeeId, employeeId);
        return repository.existsByEmployeeIdAndApprovedAtIsNotNull(employeeId);
    }

    /** Returns a plaintext template that the caller must wipe immediately after use. */
    @Transactional(readOnly = true)
    public byte[] openTemplateForSelf(Long authenticatedEmployeeId, long employeeId, String trustedModelSha256) {
        requireSameEmployee(authenticatedEmployeeId, employeeId);
        FaceEnrollment enrollment = repository.findByEmployeeId(employeeId)
                .orElseThrow(() -> new IllegalStateException("EMPLOYEE_NOT_ENROLLED"));
        if (!enrollment.getModelSha256().equals(trustedModelSha256)) {
            throw new IllegalStateException("FACE_MODEL_CHANGED_REGISTER_AGAIN");
        }
        return cipher.open(employeeId, enrollment.getEncryptedTemplate());
    }

    /** Physical deletion of the live row; backups and audit retention need separate policy. */
    @Transactional
    public void revokeForSelf(Long authenticatedEmployeeId, long employeeId) {
        requireSameEmployee(authenticatedEmployeeId, employeeId);
        repository.findByEmployeeId(employeeId).ifPresent(repository::delete);
    }

    private static void requireSameEmployee(Long authenticatedEmployeeId, long employeeId) {
        if (authenticatedEmployeeId == null || employeeId <= 0 ||
                authenticatedEmployeeId.longValue() != employeeId) {
            throw new SecurityException("FACE_ENROLLMENT_EMPLOYEE_MISMATCH");
        }
    }
}