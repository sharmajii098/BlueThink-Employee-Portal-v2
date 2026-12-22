package EmployeeManagementSystem.faceattendance;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;

/**
 * Decides a face punch from server measurements only. A photo cannot turn its head, and the
 * direction is chosen by the server for every attempt, so a ready-made video of one turn
 * fails half the time and a fresh recording is needed for each punch. The anti-spoof model
 * adds a second, independent check against photos and screens.
 */
public final class FaceLivenessRules {
    public static final int MIN_FRAMES = 4;
    public static final int MAX_FRAMES = 8;

    private FaceLivenessRules() {}

    /** The direction the person must turn, from their own point of view. */
    public enum Turn {
        LEFT, RIGHT;

        /** Sign of the yaw that counts as this turn: turning to the person's left gives positive yaw. */
        public int sign() { return this == LEFT ? 1 : -1; }

        /** The server picks the turn from the one-time challenge, so the client cannot choose it. */
        public static Turn forToken(String token) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256")
                        .digest(("BLUETHINK_FACE_TURN_V1:" + token).getBytes(StandardCharsets.US_ASCII));
                return (digest[0] & 1) == 0 ? LEFT : RIGHT;
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA256_UNAVAILABLE", e);
            }
        }

        public static Turn parse(String value) {
            return Turn.valueOf(String.valueOf(value).trim().toUpperCase(Locale.ROOT));
        }
    }

    public enum PadMode {
        /** Anti-spoof model not used. */
        OFF,
        /** Measured and shown, but does not block. Use this while collecting scores. */
        SCORE,
        /** Must pass; a missing model blocks face punches. */
        REQUIRED;

        public static PadMode parse(String value) {
            return PadMode.valueOf(String.valueOf(value).trim().toUpperCase(Locale.ROOT));
        }
    }

    public record Settings(double matchThreshold, double samePersonThreshold, double centreYaw,
                           double turnYaw, PadMode padMode, double padThreshold) {
        public Settings {
            if (!(matchThreshold > 0 && matchThreshold < 1) || !(samePersonThreshold > 0 && samePersonThreshold <= matchThreshold)) {
                throw new IllegalArgumentException("Face match thresholds must be between 0 and 1, same-person at most the match threshold.");
            }
            if (!(centreYaw > 0 && turnYaw > centreYaw && turnYaw < 1)) {
                throw new IllegalArgumentException("Head-turn settings must satisfy 0 < centre < turn < 1.");
            }
            if (!(padThreshold > 0 && padThreshold < 1) || padMode == null) {
                throw new IllegalArgumentException("Anti-spoof threshold must be between 0 and 1.");
            }
        }
    }

    /** One measured frame: match against the registered face, head turn, anti-spoof score (NaN if none). */
    public record Frame(double match, double yaw, double pad) { }

    public record Decision(boolean passed, String reason, String message, Turn turn, int frames,
                           double bestCentreMatch, double lowestMatch, double bestTurn, double padScore) {
        static Decision fail(String reason, String message, Turn turn, int frames) {
            return new Decision(false, reason, message, turn, frames, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
        }
    }

    public static Decision decide(Turn turn, List<Frame> frames, Settings s) {
        int n = frames == null ? 0 : frames.size();
        if (n < MIN_FRAMES || n > MAX_FRAMES) {
            return Decision.fail("FRAME_COUNT", "The check needs " + MIN_FRAMES + " to " + MAX_FRAMES + " photos. Please try again.", turn, n);
        }
        double lowest = 1, bestCentre = -1, bestTurn = -1, worstTurn = 1, padSum = 0;
        int padCount = 0;
        boolean centreSeen = false;
        for (Frame f : frames) {
            lowest = Math.min(lowest, f.match());
            double directed = turn.sign() * f.yaw();
            bestTurn = Math.max(bestTurn, directed);
            worstTurn = Math.min(worstTurn, directed);
            if (Math.abs(f.yaw()) <= s.centreYaw()) {
                centreSeen = true;
                bestCentre = Math.max(bestCentre, f.match());
                if (Double.isFinite(f.pad())) { padSum += f.pad(); padCount++; }
            }
        }
        double pad = padCount == 0 ? Double.NaN : padSum / padCount;
        Decision measured = new Decision(false, "", "", turn, n, centreSeen ? bestCentre : Double.NaN, lowest, bestTurn, pad);
        if (!centreSeen) return with(measured, "LOOK_STRAIGHT", "Look straight at the camera at the start and the end.");
        if (lowest < s.samePersonThreshold()) return with(measured, "DIFFERENT_FACE", "A different face appeared during the check.");
        if (bestCentre < s.matchThreshold()) return with(measured, "NOT_MATCHED", "Your face did not match your registered face.");
        if (worstTurn <= -s.turnYaw()) return with(measured, "WRONG_DIRECTION", "You turned the other way. Turn to your " + lower(turn) + ".");
        if (bestTurn < s.turnYaw()) return with(measured, "TURN_NOT_SEEN", "Turn your head further to your " + lower(turn) + ", then back.");
        if (s.padMode() == PadMode.REQUIRED) {
            if (!Double.isFinite(pad)) return with(measured, "ANTI_SPOOF_UNAVAILABLE", "The photo-and-screen check is not available. Ask HR.");
            if (pad < s.padThreshold()) return with(measured, "SPOOF_SUSPECTED", "This looks like a photo or a screen. Use your real face in good light.");
        }
        return new Decision(true, "PASSED", "Face check passed.", turn, n, bestCentre, lowest, bestTurn, pad);
    }

    private static Decision with(Decision d, String reason, String message) {
        return new Decision(false, reason, message, d.turn(), d.frames(), d.bestCentreMatch(), d.lowestMatch(), d.bestTurn(), d.padScore());
    }

    private static String lower(Turn turn) {
        return turn.name().toLowerCase(Locale.ROOT);
    }
}
