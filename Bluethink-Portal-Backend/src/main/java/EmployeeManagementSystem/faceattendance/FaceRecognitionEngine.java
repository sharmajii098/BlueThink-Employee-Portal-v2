package EmployeeManagementSystem.faceattendance;

/**
 * Contract for future SERVER-SIDE matching. The production engine must decrypt
 * an approved enrolled template inside a trusted service, verify face identity,
 * evaluate liveness/PAD, and enforce a valid one-time attendance challenge.
 * No client-supplied match boolean is ever acceptable proof.
 */
public interface FaceRecognitionEngine {
    FaceRecognitionResult verify(byte[] enrolledTemplate, byte[] cameraFrame);
}