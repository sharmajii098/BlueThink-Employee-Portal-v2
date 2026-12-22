package EmployeeManagementSystem.faceattendance;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Accepts only the exact model files this feature was tested with. */
public final class FaceModelFiles {
    public static final String DETECTOR_NAME = "face_detection_yunet_2023mar.onnx";
    public static final String RECOGNIZER_NAME = "face_recognition_sface_2021dec.onnx";
    static final String DETECTOR_SHA256 = "8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4";
    public static final String RECOGNIZER_SHA256 = "0ba9fbfa01b5270c96627c4ef784da859931e02f04419c829e83484087c34e79";

    private FaceModelFiles() {}

    public static OpenCvYuNetSFaceEngine loadEngine(Path directory) {
        Path detector = directory.resolve(DETECTOR_NAME);
        Path recognizer = directory.resolve(RECOGNIZER_NAME);
        requireDigest(detector, DETECTOR_SHA256);
        requireDigest(recognizer, RECOGNIZER_SHA256);
        return new OpenCvYuNetSFaceEngine(detector, recognizer);
    }

    static void requireDigest(Path file, String expected) {
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("Face model file is missing: " + file.getFileName());
        }
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) digest.update(buffer, 0, read);
            if (!HexFormat.of().formatHex(digest.digest()).equals(expected)) {
                throw new IllegalStateException("Face model file is not the approved version: " + file.getFileName());
            }
        } catch (IOException | NoSuchAlgorithmException error) {
            throw new IllegalStateException("Face model file cannot be verified: " + file.getFileName(), error);
        }
    }
}
