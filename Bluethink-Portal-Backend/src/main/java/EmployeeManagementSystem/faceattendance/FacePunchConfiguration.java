package EmployeeManagementSystem.faceattendance;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Files;
import java.nio.file.Path;

/** Exists only when registration (vault) and one-time challenges are both switched on. */
@Configuration
@ConditionalOnProperty(prefix = "bluethink.face-attendance", name = {"vault-enabled", "challenges-enabled"}, havingValue = "true")
public class FacePunchConfiguration {
    public static final String ANTI_SPOOF_NAME = "MiniFASNetV2.onnx";
    static final String ANTI_SPOOF_SHA256 = "b32929adc2d9c34b9486f8c4c7bc97c1b69bc0ea9befefc380e4faae4e463907";

    @Bean
    public FacePunchService facePunchService(
            FacePunchChallengeService challenges, FaceEnrollmentVault vault,
            @Value("${bluethink.face-attendance.model-dir:}") String modelDirectory,
            @Value("${bluethink.face-attendance.match-threshold:0.50}") double matchThreshold,
            @Value("${bluethink.face-attendance.same-person-threshold:0.30}") double samePersonThreshold,
            @Value("${bluethink.face-attendance.centre-yaw:0.12}") double centreYaw,
            @Value("${bluethink.face-attendance.turn-yaw:0.20}") double turnYaw,
            @Value("${bluethink.face-attendance.pad-mode:SCORE}") String padMode,
            @Value("${bluethink.face-attendance.pad-threshold:0.50}") double padThreshold) {
        if (modelDirectory.isBlank()) throw new IllegalStateException("Set BLUETHINK_FACE_MODEL_DIR");
        Path dir = Path.of(modelDirectory);
        Path detector = dir.resolve(FaceModelFiles.DETECTOR_NAME);
        Path recognizer = dir.resolve(FaceModelFiles.RECOGNIZER_NAME);
        FaceModelFiles.requireDigest(detector, FaceModelFiles.DETECTOR_SHA256);
        FaceModelFiles.requireDigest(recognizer, FaceModelFiles.RECOGNIZER_SHA256);
        FaceLivenessRules.PadMode mode = FaceLivenessRules.PadMode.parse(padMode);
        Path antiSpoof = dir.resolve(ANTI_SPOOF_NAME);
        Path antiSpoofModel = null;
        if (mode != FaceLivenessRules.PadMode.OFF && Files.isRegularFile(antiSpoof)) {
            FaceModelFiles.requireDigest(antiSpoof, ANTI_SPOOF_SHA256);
            antiSpoofModel = antiSpoof;
        }
        FaceLivenessRules.Settings settings = new FaceLivenessRules.Settings(
                matchThreshold, samePersonThreshold, centreYaw, turnYaw, mode, padThreshold);
        return new FacePunchService(challenges, vault, new OpenCvFaceAnalyzer(detector, recognizer, antiSpoofModel),
                FaceModelFiles.RECOGNIZER_SHA256, settings);
    }
}
