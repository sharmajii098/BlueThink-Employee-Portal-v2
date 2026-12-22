package EmployeeManagementSystem.faceattendance;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Face punch: a one-time challenge with a server-chosen head turn, then server-side checks of
 * every frame (one face, same person, matches the registered face, the turn happened, and the
 * anti-spoof score). The challenge is spent before any face work, so it cannot be retried.
 */
public class FacePunchService {
    private final FacePunchChallengeService challenges;
    private final FaceEnrollmentVault vault;
    private final FaceFrameAnalyzer analyzer;
    private final String modelSha256;
    private final FaceLivenessRules.Settings settings;

    public FacePunchService(FacePunchChallengeService challenges, FaceEnrollmentVault vault, FaceFrameAnalyzer analyzer,
                            String modelSha256, FaceLivenessRules.Settings settings) {
        this.challenges = Objects.requireNonNull(challenges);
        this.vault = Objects.requireNonNull(vault);
        this.analyzer = Objects.requireNonNull(analyzer);
        this.modelSha256 = Objects.requireNonNull(modelSha256);
        this.settings = Objects.requireNonNull(settings);
        if (settings.padMode() == FaceLivenessRules.PadMode.REQUIRED && !analyzer.antiSpoofAvailable()) {
            throw new IllegalStateException("Anti-spoof is set to REQUIRED but the MiniFASNetV2.onnx model is not installed.");
        }
    }

    public record Challenge(String token, FacePunchAction action, FaceLivenessRules.Turn turn, Instant expiresAt) { }

    public FaceLivenessRules.Settings settings() { return settings; }

    public boolean antiSpoofAvailable() { return analyzer.antiSpoofAvailable(); }

    public boolean isRegistered(long employeeId) {
        return vault.isEnrolledForSelf(employeeId, employeeId);
    }

    public boolean isApproved(long employeeId) {
        return vault.isApprovedForSelf(employeeId, employeeId);
    }

    public Challenge issue(long employeeId, FacePunchAction action) {
        FacePunchChallengeTicket ticket = challenges.issueForSelf(employeeId, employeeId, action);
        return new Challenge(ticket.token(), action, FaceLivenessRules.Turn.forToken(ticket.token()), ticket.expiresAt());
    }

    /** Spends the challenge first; an expired, reused or wrong-action token fails without looking at the photos. */
    public FaceLivenessRules.Decision verify(long employeeId, FacePunchAction action, String token, List<byte[]> frames) {
        FaceLivenessRules.Turn turn = token == null ? FaceLivenessRules.Turn.LEFT : FaceLivenessRules.Turn.forToken(token);
        boolean consumed;
        try {
            consumed = challenges.consumeForSelf(employeeId, employeeId, action, token);
        } catch (RuntimeException e) {
            consumed = false;
        }
        if (!consumed) {
            return FaceLivenessRules.Decision.fail("CHALLENGE_EXPIRED", "The face check expired or was already used. Start again.", turn, frames == null ? 0 : frames.size());
        }
        return evaluate(employeeId, turn, frames);
    }

    /** Practice: the same checks, without a challenge and without recording attendance. */
    public FaceLivenessRules.Decision practice(long employeeId, FaceLivenessRules.Turn turn, List<byte[]> frames) {
        return evaluate(employeeId, turn, frames);
    }

    private FaceLivenessRules.Decision evaluate(long employeeId, FaceLivenessRules.Turn turn, List<byte[]> frames) {
        int n = frames == null ? 0 : frames.size();
        if (n < FaceLivenessRules.MIN_FRAMES || n > FaceLivenessRules.MAX_FRAMES) {
            return FaceLivenessRules.decide(turn, List.of(), settings);
        }
        byte[] stored = vault.openTemplateForSelf(employeeId, employeeId, modelSha256);
        float[] reference = null;
        List<FaceLivenessRules.Frame> measured = new ArrayList<>();
        try {
            reference = SFaceEmbeddingCodec.decode(stored);
            for (byte[] frame : frames) {
                FaceFrameAnalysis analysis;
                try {
                    analysis = analyzer.analyze(frame);
                } catch (IllegalArgumentException noSingleFace) {
                    return FaceLivenessRules.Decision.fail("ONE_FACE", "Keep exactly one face, close to the camera, in every photo.", turn, n);
                }
                float[] observed = null;
                try {
                    observed = SFaceEmbeddingCodec.decode(analysis.template());
                    measured.add(new FaceLivenessRules.Frame(SFaceEmbeddingCodec.cosineSimilarity(reference, observed),
                            analysis.yaw(), settings.padMode() == FaceLivenessRules.PadMode.OFF ? Double.NaN : analysis.padRealScore()));
                } finally {
                    if (observed != null) Arrays.fill(observed, 0f);
                    analysis.wipe();
                }
            }
        } finally {
            Arrays.fill(stored, (byte) 0);
            if (reference != null) Arrays.fill(reference, 0f);
        }
        return FaceLivenessRules.decide(turn, measured, settings);
    }
}
