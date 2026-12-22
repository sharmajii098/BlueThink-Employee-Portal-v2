package EmployeeManagementSystem.faceattendance;

import EmployeeManagementSystem.faceattendance.FaceLivenessRules.Decision;
import EmployeeManagementSystem.faceattendance.FaceLivenessRules.Frame;
import EmployeeManagementSystem.faceattendance.FaceLivenessRules.PadMode;
import EmployeeManagementSystem.faceattendance.FaceLivenessRules.Settings;
import EmployeeManagementSystem.faceattendance.FaceLivenessRules.Turn;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FaceLivenessRulesTest {
    private static final Settings SCORE = new Settings(0.50, 0.30, 0.12, 0.20, PadMode.SCORE, 0.50);
    private static final Settings REQUIRED = new Settings(0.50, 0.30, 0.12, 0.20, PadMode.REQUIRED, 0.50);

    /** Straight, straight, turning left, turned left, back to straight. */
    private static List<Frame> leftTurn(double match, double pad) {
        return List.of(new Frame(match, 0.02, pad), new Frame(match, -0.03, pad), new Frame(match - 0.05, 0.15, pad),
                new Frame(match - 0.1, 0.32, pad), new Frame(match, 0.01, pad));
    }

    @Test void realPersonTurningTheRightWayPasses() {
        Decision d = FaceLivenessRules.decide(Turn.LEFT, leftTurn(0.8, 0.9), REQUIRED);
        assertTrue(d.passed(), d.message());
        assertEquals(0.8, d.bestCentreMatch(), 1e-9);
        assertEquals(0.32, d.bestTurn(), 1e-9);
        assertEquals(0.9, d.padScore(), 1e-9);
    }

    @Test void aStillPhotoCannotTurnItsHead() {
        List<Frame> photo = List.of(new Frame(0.9, 0.01, 0.9), new Frame(0.9, 0.02, 0.9), new Frame(0.9, 0.0, 0.9), new Frame(0.9, 0.01, 0.9));
        Decision d = FaceLivenessRules.decide(Turn.LEFT, photo, SCORE);
        assertFalse(d.passed());
        assertEquals("TURN_NOT_SEEN", d.reason());
    }

    @Test void turningTheOtherWayFails() {
        Decision d = FaceLivenessRules.decide(Turn.RIGHT, leftTurn(0.8, 0.9), SCORE);
        assertEquals("WRONG_DIRECTION", d.reason());
    }

    @Test void someoneElseDoesNotMatch() {
        assertEquals("NOT_MATCHED", FaceLivenessRules.decide(Turn.LEFT, leftTurn(0.45, 0.9), SCORE).reason());
    }

    @Test void aFaceSwapMidwayIsCaught() {
        List<Frame> swap = List.of(new Frame(0.9, 0.0, 0.9), new Frame(0.9, 0.02, 0.9), new Frame(0.1, 0.3, 0.9), new Frame(0.9, 0.0, 0.9));
        assertEquals("DIFFERENT_FACE", FaceLivenessRules.decide(Turn.LEFT, swap, SCORE).reason());
    }

    @Test void noStraightFrameFails() {
        List<Frame> turned = List.of(new Frame(0.9, 0.3, 0.9), new Frame(0.9, 0.25, 0.9), new Frame(0.9, 0.3, 0.9), new Frame(0.9, 0.35, 0.9));
        assertEquals("LOOK_STRAIGHT", FaceLivenessRules.decide(Turn.LEFT, turned, SCORE).reason());
    }

    @Test void antiSpoofBlocksOnlyWhenRequired() {
        assertTrue(FaceLivenessRules.decide(Turn.LEFT, leftTurn(0.8, 0.2), SCORE).passed());
        assertEquals("SPOOF_SUSPECTED", FaceLivenessRules.decide(Turn.LEFT, leftTurn(0.8, 0.2), REQUIRED).reason());
        assertEquals("ANTI_SPOOF_UNAVAILABLE", FaceLivenessRules.decide(Turn.LEFT, leftTurn(0.8, Double.NaN), REQUIRED).reason());
    }

    @Test void tooFewOrTooManyPhotosFail() {
        assertEquals("FRAME_COUNT", FaceLivenessRules.decide(Turn.LEFT, leftTurn(0.8, 0.9).subList(0, 3), SCORE).reason());
        assertEquals("FRAME_COUNT", FaceLivenessRules.decide(Turn.LEFT, List.of(), SCORE).reason());
    }

    @Test void theTurnComesFromTheTokenAndIsStable() {
        Turn first = Turn.forToken("abc");
        assertEquals(first, Turn.forToken("abc"));
        boolean left = false, right = false;
        for (int i = 0; i < 64; i++) {
            if (Turn.forToken("token-" + i) == Turn.LEFT) left = true; else right = true;
        }
        assertTrue(left && right, "both directions must be used");
    }

    @Test void badSettingsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Settings(0.5, 0.6, 0.12, 0.20, PadMode.SCORE, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new Settings(0.5, 0.3, 0.25, 0.20, PadMode.SCORE, 0.5));
    }
}
