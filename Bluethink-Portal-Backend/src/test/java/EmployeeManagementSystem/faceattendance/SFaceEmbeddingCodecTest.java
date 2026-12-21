package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;

class SFaceEmbeddingCodecTest {
    private static float[] oneHot(int index) {
        float[] v = new float[SFaceEmbeddingCodec.DIMENSIONS];
        v[index] = 1.0f;
        return v;
    }
    @Test void roundTripPreserves128DimensionalEmbedding() {
        float[] original = oneHot(17);
        byte[] encoded = SFaceEmbeddingCodec.encode(original);
        assertEquals(516, encoded.length);
        assertArrayEquals(original, SFaceEmbeddingCodec.decode(encoded));
    }
    @Test void cosineIsHighOnlyForSimilarVectors() {
        assertEquals(1.0, SFaceEmbeddingCodec.cosineSimilarity(oneHot(1), oneHot(1)), 1e-9);
        assertEquals(0.0, SFaceEmbeddingCodec.cosineSimilarity(oneHot(1), oneHot(2)), 1e-9);
        float[] negative = oneHot(1); negative[1] = -1;
        assertEquals(-1.0, SFaceEmbeddingCodec.cosineSimilarity(oneHot(1), negative), 1e-9);
    }
    @Test void corruptTemplatesFailClosed() {
        assertThrows(IllegalArgumentException.class, () -> SFaceEmbeddingCodec.decode(null));
        assertThrows(IllegalArgumentException.class, () -> SFaceEmbeddingCodec.decode(new byte[516]));
        byte[] wrong = SFaceEmbeddingCodec.encode(oneHot(0));
        wrong[0] ^= 1;
        assertThrows(IllegalArgumentException.class, () -> SFaceEmbeddingCodec.decode(wrong));
    }
    @Test void nonFiniteAndZeroVectorsAreRejected() {
        float[] nan = oneHot(0); nan[1] = Float.NaN;
        assertThrows(IllegalArgumentException.class, () -> SFaceEmbeddingCodec.encode(nan));
        assertThrows(IllegalArgumentException.class, () -> SFaceEmbeddingCodec.encode(new float[128]));
        assertThrows(IllegalArgumentException.class, () -> SFaceEmbeddingCodec.encode(Arrays.copyOf(oneHot(0), 127)));
    }
    @Test void matchingWithoutLivenessIsNotAuthorization() {
        assertFalse(new FaceRecognitionResult(true, false, "LIVENESS_NOT_IMPLEMENTED").acceptedByEngine());
    }
}