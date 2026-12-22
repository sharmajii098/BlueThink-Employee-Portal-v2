package EmployeeManagementSystem.faceattendance;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Registers, tests and deletes the signed-in employee's own face template.
 * Images stay in memory and are never stored. Nothing here can record attendance:
 * liveness is not checked, so a photo of the employee would pass the match test.
 */
public class FaceRegistrationService {
    public static final String POLICY_VERSION = "2026-12-v1";
    static final int FRAMES = 3;
    /** Frames of one sitting must agree more strongly than the 0.363 match threshold. */
    static final double MIN_FRAME_AGREEMENT = 0.55;

    private final FaceEnrollmentVault vault;
    private final FaceTemplateExtractor extractor;
    private final FaceRecognitionEngine engine;
    private final String modelSha256;

    public FaceRegistrationService(FaceEnrollmentVault vault, FaceTemplateExtractor extractor,
                                   FaceRecognitionEngine engine, String modelSha256) {
        this.vault = Objects.requireNonNull(vault);
        this.extractor = Objects.requireNonNull(extractor);
        this.engine = Objects.requireNonNull(engine);
        this.modelSha256 = Objects.requireNonNull(modelSha256);
    }

    public boolean isRegistered(long employeeId) {
        return vault.isEnrolledForSelf(employeeId, employeeId);
    }

    public void register(long employeeId, boolean agreed, String policyVersion, List<byte[]> frames) {
        if (!agreed || !POLICY_VERSION.equals(policyVersion)) {
            throw new IllegalArgumentException("Read and accept the current face data notice first.");
        }
        if (frames == null || frames.size() != FRAMES) {
            throw new IllegalArgumentException("Exactly " + FRAMES + " photos are required.");
        }
        if (isRegistered(employeeId)) {
            throw new IllegalStateException("Your face is already registered. Delete it before registering again.");
        }
        List<float[]> vectors = new ArrayList<>();
        float[] average = new float[SFaceEmbeddingCodec.DIMENSIONS];
        byte[] template = null;
        try {
            for (byte[] frame : frames) vectors.add(vector(frame));
            for (int i = 0; i < vectors.size(); i++) {
                for (int j = i + 1; j < vectors.size(); j++) {
                    if (SFaceEmbeddingCodec.cosineSimilarity(vectors.get(i), vectors.get(j)) < MIN_FRAME_AGREEMENT) {
                        throw new IllegalArgumentException("The photos do not look alike enough. Face the camera in good light and try again.");
                    }
                }
            }
            for (float[] vector : vectors) addNormalised(average, vector);
            template = SFaceEmbeddingCodec.encode(average);
            vault.enrollForSelf(employeeId, employeeId, true, policyVersion, modelSha256, template);
        } finally {
            for (float[] vector : vectors) Arrays.fill(vector, 0f);
            Arrays.fill(average, 0f);
            if (template != null) Arrays.fill(template, (byte) 0);
        }
    }

    /** Practice check only. The answer must never be used to record attendance. */
    public boolean testMatch(long employeeId, byte[] frame) {
        byte[] stored = vault.openTemplateForSelf(employeeId, employeeId, modelSha256);
        try {
            return engine.verify(stored, frame).matched();
        } finally {
            Arrays.fill(stored, (byte) 0);
        }
    }

    /** Score of the camera photos against the stored face, and whether every photo reached the threshold. */
    public record MatchScore(boolean matched, double lowestScore, double threshold) { }

    /**
     * Practice check with a score: every photo must reach the threshold, so one lucky frame cannot pass.
     * The answer must never be used to record attendance.
     */
    public MatchScore scoreMatch(long employeeId, List<byte[]> frames, double threshold) {
        if (frames == null || frames.isEmpty() || frames.size() > FRAMES) {
            throw new IllegalArgumentException("Send 1 to " + FRAMES + " photos.");
        }
        if (!(threshold > 0 && threshold < 1)) throw new IllegalStateException("The face match threshold must be between 0 and 1.");
        byte[] stored = vault.openTemplateForSelf(employeeId, employeeId, modelSha256);
        float[] reference = null;
        double lowest = 1.0;
        try {
            reference = SFaceEmbeddingCodec.decode(stored);
            for (byte[] frame : frames) {
                float[] observed = vector(frame);
                try {
                    lowest = Math.min(lowest, SFaceEmbeddingCodec.cosineSimilarity(reference, observed));
                } finally {
                    Arrays.fill(observed, 0f);
                }
            }
        } finally {
            Arrays.fill(stored, (byte) 0);
            if (reference != null) Arrays.fill(reference, 0f);
        }
        return new MatchScore(lowest >= threshold, Math.round(lowest * 100) / 100.0, threshold);
    }
    public void delete(long employeeId) {
        vault.revokeForSelf(employeeId, employeeId);
    }

    private float[] vector(byte[] frame) {
        byte[] template = null;
        try {
            template = extractor.createTemplate(frame);
            return SFaceEmbeddingCodec.decode(template);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("EXACTLY_ONE_FACE_REQUIRED".equals(error.getMessage())
                    ? "Each photo must show exactly one clear face."
                    : "A photo could not be read. Please try again.");
        } finally {
            if (template != null) Arrays.fill(template, (byte) 0);
        }
    }

    private static void addNormalised(float[] sum, float[] vector) {
        double norm = 0;
        for (float value : vector) norm += (double) value * value;
        norm = Math.sqrt(norm);
        for (int i = 0; i < sum.length; i++) sum[i] += (float) (vector[i] / norm);
    }
}
