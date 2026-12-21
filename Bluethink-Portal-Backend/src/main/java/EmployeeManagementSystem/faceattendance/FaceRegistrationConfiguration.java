package EmployeeManagementSystem.faceattendance;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;

/** Exists only when registration is switched on; startup fails if a model is missing or altered. */
@Configuration
@ConditionalOnProperty(prefix = "bluethink.face-attendance", name = "vault-enabled", havingValue = "true")
public class FaceRegistrationConfiguration {
    @Bean
    public FaceRegistrationService faceRegistrationService(
            FaceEnrollmentVault vault,
            @Value("${bluethink.face-attendance.model-dir:}") String modelDirectory) {
        if (modelDirectory.isBlank()) throw new IllegalStateException("Set BLUETHINK_FACE_MODEL_DIR");
        OpenCvYuNetSFaceEngine engine = FaceModelFiles.loadEngine(Path.of(modelDirectory));
        return new FaceRegistrationService(vault, engine, engine, FaceModelFiles.RECOGNIZER_SHA256);
    }
}
