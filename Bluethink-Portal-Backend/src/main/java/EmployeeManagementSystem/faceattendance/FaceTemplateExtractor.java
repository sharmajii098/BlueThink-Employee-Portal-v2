package EmployeeManagementSystem.faceattendance;

/** Turns one camera image into an in-memory face template. Callers must wipe the result. */
public interface FaceTemplateExtractor {
    byte[] createTemplate(byte[] jpegOrPng);
}
