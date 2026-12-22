package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FaceCaptureFrameSequenceTest {
    private static byte[] transportJpeg(int length) {
        byte[] bytes = new byte[length];
        bytes[0] = (byte) 0xff;
        bytes[1] = (byte) 0xd8;
        bytes[length - 2] = (byte) 0xff;
        bytes[length - 1] = (byte) 0xd9;
        return bytes;
    }

    private static byte[][] goodFrames() {
        return new byte[][] {
            transportJpeg(128), transportJpeg(128), transportJpeg(128)
        };
    }

    @Test void deepCopiesFramesAndRejectsAccessAfterClose() {
        byte[][] originals = goodFrames();
        FaceCaptureFrameSequence capture = new FaceCaptureFrameSequence(originals, new long[]{0, 350, 700});
        assertEquals(3, capture.frameCount());
        originals[0][0] = 0;
        assertEquals(255, capture.copyJpegFrame(0)[0] & 255);
        byte[] readBack = capture.copyJpegFrame(0);
        readBack[0] = 0;
        assertEquals(255, capture.copyJpegFrame(0)[0] & 255);
        assertEquals(700L, capture.untrustedClientElapsedMillis(2));
        capture.close();
        capture.close();
        assertThrows(IllegalStateException.class, capture::frameCount);
        assertThrows(IllegalStateException.class, () -> capture.copyJpegFrame(0));
    }

    @Test void rejectsSingleFrameAndMismatchedCounts() {
        assertThrows(IllegalArgumentException.class,
            () -> new FaceCaptureFrameSequence(new byte[][]{transportJpeg(128)}, new long[]{0}));
        assertThrows(IllegalArgumentException.class,
            () -> new FaceCaptureFrameSequence(goodFrames(), new long[]{0, 700}));
    }

    @Test void rejectsInvalidTransportHeadersAndOversizedFrames() {
        byte[][] invalid = goodFrames();
        invalid[1][0] = 0;
        assertThrows(IllegalArgumentException.class,
            () -> new FaceCaptureFrameSequence(invalid, new long[]{0, 350, 700}));
        byte[][] large = goodFrames();
        large[1] = transportJpeg(FaceCaptureFrameSequence.MAX_FRAME_BYTES + 1);
        assertThrows(IllegalArgumentException.class,
            () -> new FaceCaptureFrameSequence(large, new long[]{0, 350, 700}));
    }

    @Test void rejectsUntrustedTimestampOrderingAndShortCapture() {
        assertThrows(IllegalArgumentException.class,
            () -> new FaceCaptureFrameSequence(goodFrames(), new long[]{0, 200, 200}));
        assertThrows(IllegalArgumentException.class,
            () -> new FaceCaptureFrameSequence(goodFrames(), new long[]{0, 100, 200}));
        assertThrows(IllegalArgumentException.class,
            () -> new FaceCaptureFrameSequence(goodFrames(), new long[]{0, 350, 10001}));
    }

    @Test void doesNotChangeDenyAllLivenessBehavior() {
        assertFalse(new UnavailableFaceLivenessVerifier().verifyForChallenge(
            42L, FacePunchAction.PUNCH_IN, "z".repeat(43), transportJpeg(128)));
    }
}