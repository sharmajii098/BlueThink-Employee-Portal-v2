package EmployeeManagementSystem.faceattendance;

/** Measures one camera frame on the server. Throws IllegalArgumentException unless exactly one usable face is visible. */
public interface FaceFrameAnalyzer {
    FaceFrameAnalysis analyze(byte[] jpegOrPng);

    /** True when an anti-spoof (presentation attack) model is loaded. */
    boolean antiSpoofAvailable();
}
