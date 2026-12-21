package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

/** Source-level regression check. Does not replace HTTP integration tests. */
class FaceAttendanceEndpointWiringTest {
    @Test
    void bothPunchEntryPointsInvokeTheGuardFirst() throws Exception {
        Path file = Path.of("src", "main", "java", "EmployeeManagementSystem", "controller", "FrontendApiController.java");
        String source = Files.readString(file, StandardCharsets.UTF_8);
        String punchIn = "public Map<String, Object> punchIn(Authentication auth, @RequestBody(required = false) Map<String, Object> body) {";
        String punchOut = "public Map<String, Object> punchOut(Authentication auth) {";
        String guard = "faceAttendanceGuard.requireVerifiedPunchOrAuthorizedFallback();";
        assertTrue(source.contains(punchIn + "\n        " + guard) || source.contains(punchIn + "\r\n        " + guard));
        assertTrue(source.contains(punchOut + "\n        " + guard) || source.contains(punchOut + "\r\n        " + guard));
        assertEquals(2, source.split(java.util.regex.Pattern.quote(guard), -1).length - 1);
    }
}