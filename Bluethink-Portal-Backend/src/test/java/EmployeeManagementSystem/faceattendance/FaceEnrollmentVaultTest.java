package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FaceEnrollmentVaultTest {
    @Mock FaceEnrollmentRepository repository;

    private static String randomKey() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }
    private static byte[] template() {
        float[] v = new float[128];
        v[5] = 0.9f;
        return SFaceEmbeddingCodec.encode(v);
    }
    @Test void agreedSelfEnrollmentSavesEncryptedBiometricOnly() {
        String key = randomKey();
        FaceEnrollmentVault vault = new FaceEnrollmentVault(repository, key);
        vault.enrollForSelf(42L, 42L, true, "policy-v1", "a".repeat(64), template());
        ArgumentCaptor<FaceEnrollment> captor = ArgumentCaptor.forClass(FaceEnrollment.class);
        verify(repository).save(captor.capture());
        FaceEnrollment record = captor.getValue();
        assertEquals(42L, record.getEmployeeId());
        assertEquals("policy-v1", record.getPolicyVersion());
        assertEquals("a".repeat(64), record.getModelSha256());
        assertNotNull(record.getEnrolledAt());
        assertFalse(java.util.Arrays.equals(template(), record.getEncryptedTemplate()));
        byte[] decrypted = new BiometricTemplateCipher(key).open(42L, record.getEncryptedTemplate());
        try { assertArrayEquals(template(), decrypted); }
        finally { java.util.Arrays.fill(decrypted, (byte) 0); }
    }
    @Test void wrongEmployeeOrNoAgreementNeverWrites() {
        FaceEnrollmentVault vault = new FaceEnrollmentVault(repository, randomKey());
        assertThrows(SecurityException.class,
                () -> vault.enrollForSelf(2L, 3L, true, "policy-v1", "b".repeat(64), template()));
        assertThrows(SecurityException.class,
                () -> vault.enrollForSelf(2L, 2L, false, "policy-v1", "b".repeat(64), template()));
        verifyNoInteractions(repository);
    }
    @Test void secondEnrollmentDeniedAndRevocationRestrictedToSelf() {
        FaceEnrollmentVault vault = new FaceEnrollmentVault(repository, randomKey());
        when(repository.existsByEmployeeId(2L)).thenReturn(true);
        assertThrows(IllegalStateException.class,
                () -> vault.enrollForSelf(2L, 2L, true, "policy-v1", "b".repeat(64), template()));
        verify(repository, never()).save(any());
        assertThrows(SecurityException.class, () -> vault.revokeForSelf(9L, 2L));
        FaceEnrollment saved = new FaceEnrollment(2L, new byte[]{1}, "b".repeat(64), "policy-v1", java.time.Instant.now());
        when(repository.findByEmployeeId(2L)).thenReturn(Optional.of(saved));
        vault.revokeForSelf(2L, 2L);
        verify(repository).delete(saved);
    }
    @Test void missingSecretCannotStartVault() {
        assertThrows(IllegalArgumentException.class, () -> new FaceEnrollmentVault(repository, ""));
    }
}