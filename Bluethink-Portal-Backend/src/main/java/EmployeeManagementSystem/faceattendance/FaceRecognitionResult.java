package EmployeeManagementSystem.faceattendance;

/** A server-side inference result, not an attendance authorization token. */
public record FaceRecognitionResult(boolean matched, boolean livenessPassed, String code) {
    public boolean acceptedByEngine() {
        return matched && livenessPassed;
    }
}