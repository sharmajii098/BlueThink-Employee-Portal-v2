package EmployeeManagementSystem.faceattendance;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * In-memory SFace feature serialization. NEVER store this plaintext in a DB.
 * A 128D embedding is biometric personal data and requires encrypted,
 * employee-bound storage plus retention and deletion controls in a later phase.
 */
public final class SFaceEmbeddingCodec {
    private static final byte[] MAGIC = {'B', 'T', 'F', '1'};
    public static final int DIMENSIONS = 128;
    private static final int BYTES = 4 + DIMENSIONS * Float.BYTES;

    private SFaceEmbeddingCodec() {}

    public static byte[] encode(float[] vector) {
        validate(vector);
        ByteBuffer out = ByteBuffer.allocate(BYTES).order(ByteOrder.LITTLE_ENDIAN);
        out.put(MAGIC);
        for (float value : vector) out.putFloat(value);
        return out.array();
    }

    public static float[] decode(byte[] template) {
        if (template == null || template.length != BYTES) {
            throw new IllegalArgumentException("INVALID_TEMPLATE_LENGTH");
        }
        ByteBuffer in = ByteBuffer.wrap(template).order(ByteOrder.LITTLE_ENDIAN);
        for (byte expected : MAGIC) {
            if (in.get() != expected) throw new IllegalArgumentException("INVALID_TEMPLATE_VERSION");
        }
        float[] vector = new float[DIMENSIONS];
        for (int i = 0; i < DIMENSIONS; i++) vector[i] = in.getFloat();
        validate(vector);
        return vector;
    }

    public static double cosineSimilarity(float[] left, float[] right) {
        validate(left);
        validate(right);
        double dot = 0, a2 = 0, b2 = 0;
        for (int i = 0; i < DIMENSIONS; i++) {
            dot += (double) left[i] * right[i];
            a2 += (double) left[i] * left[i];
            b2 += (double) right[i] * right[i];
        }
        if (a2 <= 0 || b2 <= 0) throw new IllegalArgumentException("ZERO_NORM_TEMPLATE");
        double result = dot / (Math.sqrt(a2) * Math.sqrt(b2));
        if (!Double.isFinite(result)) throw new IllegalArgumentException("INVALID_COSINE_SCORE");
        return Math.max(-1.0, Math.min(1.0, result));
    }

    private static void validate(float[] vector) {
        if (vector == null || vector.length != DIMENSIONS) {
            throw new IllegalArgumentException("INVALID_TEMPLATE_DIMENSIONS");
        }
        boolean nonzero = false;
        for (float value : vector) {
            if (!Float.isFinite(value)) throw new IllegalArgumentException("NONFINITE_TEMPLATE_VALUE");
            if (value != 0f) nonzero = true;
        }
        if (!nonzero) throw new IllegalArgumentException("ZERO_NORM_TEMPLATE");
    }
}