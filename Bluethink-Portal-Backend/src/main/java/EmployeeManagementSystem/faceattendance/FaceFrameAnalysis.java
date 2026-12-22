package EmployeeManagementSystem.faceattendance;

import java.util.Arrays;

/**
 * What the server measured in one camera frame. The template is a plaintext face vector:
 * callers must wipe it with {@link #wipe()} as soon as it has been compared.
 *
 * @param template     SFace vector of the single face in the frame
 * @param yaw          head turn: 0 looking straight, positive = turned to the person's left,
 *                     negative = turned to the person's right (nose offset / eye distance)
 * @param padRealScore probability from the anti-spoof model that this is a real face,
 *                     or NaN when no anti-spoof model is installed
 */
public record FaceFrameAnalysis(byte[] template, double yaw, double padRealScore) {
    public void wipe() {
        if (template != null) Arrays.fill(template, (byte) 0);
    }
}
