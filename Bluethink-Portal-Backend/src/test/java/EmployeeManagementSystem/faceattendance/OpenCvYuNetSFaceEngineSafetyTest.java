package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class OpenCvYuNetSFaceEngineSafetyTest {
    @Test void absentModelFilesDoNotCreateEngine() {
        assertThrows(IllegalArgumentException.class, () -> new OpenCvYuNetSFaceEngine(
                Path.of("model-not-present-yunet-14d.onnx"), Path.of("model-not-present-sface-14d.onnx")));
    }
    @Test void recognitionContractCannotAuthorizeWithoutPad() {
        FaceRecognitionEngine engine = new UnavailableFaceRecognitionEngine();
        assertFalse(engine.verify(new byte[0], new byte[0]).acceptedByEngine());
    }
}