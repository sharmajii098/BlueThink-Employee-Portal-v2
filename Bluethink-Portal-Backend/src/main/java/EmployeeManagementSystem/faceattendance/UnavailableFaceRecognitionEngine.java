package EmployeeManagementSystem.faceattendance;

/**
 * Deliberate fail-closed placeholder until an evaluated free OpenCV/ONNX model,
 * secure enrollment, liveness checking, and challenge verification exist.
 * This is NOT a face-recognition implementation.
 */
public final class UnavailableFaceRecognitionEngine implements FaceRecognitionEngine {
    @Override
    public FaceRecognitionResult verify(byte[] enrolledTemplate, byte[] cameraFrame) {
        return new FaceRecognitionResult(false, false, "ENGINE_NOT_CONFIGURED");
    }
}