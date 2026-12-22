package EmployeeManagementSystem.faceattendance;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * AES-256-GCM biometric template envelope. Biometric templates are sensitive.
 * Never log or persist plaintext vectors, keys or camera images.
 * AAD binds each encrypted template to one employee ID and this purpose.
 * This class is not exposed as a public API or attendance authorization proof.
 */
public final class BiometricTemplateCipher {
    private static final byte[] MAGIC = {'B', 'T', 'E', '1'};
    private static final int IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int KEY_LENGTH = 32;
    private static final int TEMPLATE_LENGTH = 4 + 128 * Float.BYTES;
    private static final int ENVELOPE_LENGTH = MAGIC.length + IV_LENGTH + TEMPLATE_LENGTH + GCM_TAG_BITS / 8;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public BiometricTemplateCipher(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalArgumentException("FACE_TEMPLATE_KEY_NOT_CONFIGURED");
        }
        byte[] raw;
        try { raw = Base64.getDecoder().decode(base64Key); }
        catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("INVALID_FACE_TEMPLATE_KEY_ENCODING");
        }
        try {
            if (raw.length != KEY_LENGTH) throw new IllegalArgumentException("FACE_TEMPLATE_KEY_MUST_BE_256_BITS");
            key = new SecretKeySpec(raw, "AES");
        } finally { Arrays.fill(raw, (byte) 0); }
    }

    public byte[] seal(long employeeId, byte[] plaintextTemplate) {
        requireEmployee(employeeId);
        float[] decoded = SFaceEmbeddingCodec.decode(plaintextTemplate);
        Arrays.fill(decoded, 0f);
        byte[] iv = new byte[IV_LENGTH];
        random.nextBytes(iv);
        byte[] ciphertext = null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(aad(employeeId));
            ciphertext = cipher.doFinal(plaintextTemplate);
            return ByteBuffer.allocate(MAGIC.length + iv.length + ciphertext.length)
                    .put(MAGIC).put(iv).put(ciphertext).array();
        } catch (GeneralSecurityException e) {
            throw new SecurityException("FACE_TEMPLATE_ENCRYPTION_UNAVAILABLE");
        } finally {
            if (ciphertext != null) Arrays.fill(ciphertext, (byte) 0);
        }
    }

    /**
     * Only trusted internal verification services may call this method.
     * The caller MUST zero the returned plaintext after using it.
     */
    public byte[] open(long employeeId, byte[] envelope) {
        requireEmployee(employeeId);
        if (envelope == null || envelope.length != ENVELOPE_LENGTH) {
            throw new SecurityException("ENCRYPTED_TEMPLATE_INVALID");
        }
        ByteBuffer bytes = ByteBuffer.wrap(envelope);
        byte[] magic = new byte[MAGIC.length];
        bytes.get(magic);
        if (!Arrays.equals(magic, MAGIC)) throw new SecurityException("ENCRYPTED_TEMPLATE_INVALID");
        byte[] iv = new byte[IV_LENGTH];
        bytes.get(iv);
        byte[] ciphertext = new byte[bytes.remaining()];
        bytes.get(ciphertext);
        byte[] plaintext = null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(aad(employeeId));
            plaintext = cipher.doFinal(ciphertext);
            float[] decoded = SFaceEmbeddingCodec.decode(plaintext);
            Arrays.fill(decoded, 0f);
            byte[] result = plaintext;
            plaintext = null; // ownership transfers to caller, which must wipe it
            return result;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new SecurityException("ENCRYPTED_TEMPLATE_AUTHENTICATION_FAILED");
        } finally {
            Arrays.fill(ciphertext, (byte) 0);
            if (plaintext != null) Arrays.fill(plaintext, (byte) 0);
        }
    }

    private static byte[] aad(long employeeId) {
        return ("BLUETHINK_FACE_ENROLLMENT_V1_EMPLOYEE:" + employeeId)
                .getBytes(StandardCharsets.UTF_8);
    }

    private static void requireEmployee(long employeeId) {
        if (employeeId <= 0) throw new IllegalArgumentException("INVALID_EMPLOYEE_ID");
    }
}