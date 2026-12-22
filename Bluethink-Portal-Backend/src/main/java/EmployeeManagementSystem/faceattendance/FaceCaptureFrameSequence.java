package EmployeeManagementSystem.faceattendance;

import java.util.Arrays;

/**
 * Bounded in-memory transport for a small sequence of JPEG camera frames.
 *
 * WARNING: File signatures and client-provided elapsed times are UNTRUSTED.
 * This class does NOT establish challenge binding, camera authenticity,
 * face identity, or liveness/presentation-attack detection. It MUST NOT
 * authorize attendance. A real server-side PAD implementation is still required.
 */
public final class FaceCaptureFrameSequence implements AutoCloseable {
    public static final int MIN_FRAMES = 3;
    public static final int MAX_FRAMES = 8;
    public static final int MAX_FRAME_BYTES = 2 * 1024 * 1024;
    public static final long MAX_SEQUENCE_BYTES = 8L * 1024 * 1024;
    public static final long MIN_SPAN_MS = 500L;
    public static final long MAX_SPAN_MS = 10_000L;

    private final byte[][] jpegFrames;
    private final long[] untrustedClientElapsedMillis;
    private boolean closed;

    public FaceCaptureFrameSequence(byte[][] inputFrames, long[] clientElapsedMillis) {
        if (inputFrames == null || clientElapsedMillis == null ||
                inputFrames.length != clientElapsedMillis.length ||
                inputFrames.length < MIN_FRAMES || inputFrames.length > MAX_FRAMES) {
            throw new IllegalArgumentException("INVALID_CAPTURE_FRAME_COUNT");
        }
        if (clientElapsedMillis[0] != 0L) {
            throw new IllegalArgumentException("INVALID_CAPTURE_OFFSETS");
        }
        long totalBytes = 0L;
        for (int i = 0; i < inputFrames.length; i++) {
            byte[] frame = inputFrames[i];
            if (frame == null || frame.length < 4 || frame.length > MAX_FRAME_BYTES ||
                    (frame[0] & 255) != 255 || (frame[1] & 255) != 216 ||
                    (frame[frame.length - 2] & 255) != 255 ||
                    (frame[frame.length - 1] & 255) != 217) {
                throw new IllegalArgumentException("INVALID_JPEG_FRAME_TRANSPORT");
            }
            totalBytes += frame.length;
            if (totalBytes > MAX_SEQUENCE_BYTES) {
                throw new IllegalArgumentException("CAPTURE_SEQUENCE_TOO_LARGE");
            }
            if (clientElapsedMillis[i] < 0L ||
                    clientElapsedMillis[i] > MAX_SPAN_MS ||
                    (i > 0 && clientElapsedMillis[i] <= clientElapsedMillis[i - 1])) {
                throw new IllegalArgumentException("INVALID_CAPTURE_OFFSETS");
            }
        }
        if (clientElapsedMillis[clientElapsedMillis.length - 1] < MIN_SPAN_MS) {
            throw new IllegalArgumentException("CAPTURE_DURATION_TOO_SHORT");
        }
        this.jpegFrames = new byte[inputFrames.length][];
        for (int i = 0; i < inputFrames.length; i++) {
            this.jpegFrames[i] = inputFrames[i].clone();
        }
        this.untrustedClientElapsedMillis = clientElapsedMillis.clone();
    }

    public synchronized int frameCount() {
        requireOpen();
        return jpegFrames.length;
    }

    public synchronized byte[] copyJpegFrame(int index) {
        requireOpen();
        return jpegFrames[index].clone();
    }

    public synchronized long untrustedClientElapsedMillis(int index) {
        requireOpen();
        return untrustedClientElapsedMillis[index];
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("CAPTURE_SEQUENCE_CLOSED");
        }
    }

    @Override
    public synchronized void close() {
        if (!closed) {
            for (byte[] frame : jpegFrames) {
                Arrays.fill(frame, (byte) 0);
            }
            Arrays.fill(untrustedClientElapsedMillis, 0L);
            closed = true;
        }
    }
}