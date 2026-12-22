package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** Model-load and negative-control inference, no human photos are used. */
class OpenCvYuNetSFaceSmokeTest {
    @Test void bothModelsLoadAndBlankFrameCannotEnroll() throws Exception {
        String detector = System.getProperty("bluethink.faceattendance.yunet", "");
        String recognizer = System.getProperty("bluethink.faceattendance.sface", "");
        Assumptions.assumeTrue(!detector.isBlank() && !recognizer.isBlank(), "Models not configured");
        Assumptions.assumeTrue(Files.isRegularFile(Path.of(detector)) && Files.isRegularFile(Path.of(recognizer)),
                "Models absent");
        OpenCvYuNetSFaceEngine engine = new OpenCvYuNetSFaceEngine(Path.of(detector), Path.of(recognizer));
        BufferedImage blank = new BufferedImage(320, 320, BufferedImage.TYPE_3BYTE_BGR);
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(blank, "jpg", encoded));
        IllegalArgumentException err = assertThrows(IllegalArgumentException.class,
                () -> engine.createTemplate(encoded.toByteArray()));
        assertEquals("EXACTLY_ONE_FACE_REQUIRED", err.getMessage());
        FaceRecognitionResult result = engine.verify(new byte[516], encoded.toByteArray());
        assertFalse(result.acceptedByEngine());
    }
}