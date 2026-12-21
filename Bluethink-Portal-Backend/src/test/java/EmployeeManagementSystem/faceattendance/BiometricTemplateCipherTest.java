package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;

class BiometricTemplateCipherTest {
    private static BiometricTemplateCipher newCipher() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        try { return new BiometricTemplateCipher(Base64.getEncoder().encodeToString(key)); }
        finally { Arrays.fill(key, (byte) 0); }
    }
    private static byte[] template() {
        float[] values = new float[128];
        values[0] = 0.75f;
        values[42] = -0.2f;
        return SFaceEmbeddingCodec.encode(values);
    }
    @Test void encryptsAndDecryptsBoundToOneEmployee() {
        BiometricTemplateCipher cipher = newCipher();
        byte[] original = template();
        byte[] sealed = cipher.seal(101, original);
        assertFalse(Arrays.equals(original, sealed));
        byte[] plain = cipher.open(101, sealed);
        try { assertArrayEquals(original, plain); }
        finally { Arrays.fill(plain, (byte) 0); }
        assertThrows(SecurityException.class, () -> cipher.open(102, sealed));
    }
    @Test void freshIvAndTamperDetection() {
        BiometricTemplateCipher cipher = newCipher();
        byte[] original = template();
        byte[] first = cipher.seal(101, original);
        byte[] second = cipher.seal(101, original);
        assertFalse(Arrays.equals(first, second));
        first[first.length - 1] ^= 1;
        assertThrows(SecurityException.class, () -> cipher.open(101, first));
        assertThrows(SecurityException.class, () -> cipher.open(101, new byte[0]));
    }
    @Test void missingKeyAndInvalidEmbeddingFailClosed() {
        assertThrows(IllegalArgumentException.class, () -> new BiometricTemplateCipher(""));
        assertThrows(IllegalArgumentException.class,
                () -> new BiometricTemplateCipher(Base64.getEncoder().encodeToString(new byte[16])));
        assertThrows(IllegalArgumentException.class, () -> newCipher().seal(101, new byte[516]));
        assertThrows(IllegalArgumentException.class, () -> newCipher().seal(0, template()));
    }
}