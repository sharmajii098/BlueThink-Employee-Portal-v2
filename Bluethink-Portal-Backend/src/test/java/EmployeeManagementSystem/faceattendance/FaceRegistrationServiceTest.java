package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FaceRegistrationServiceTest {
    private static final String MODEL = "a".repeat(64);
    private static final String POLICY = FaceRegistrationService.POLICY_VERSION;
    private final FaceEnrollmentVault vault = mock(FaceEnrollmentVault.class);

    /** Test extractor: the first byte of the "photo" selects which synthetic face it shows. */
    private static byte[] template(byte[] photo) {
        if (photo[0] == 0) throw new IllegalArgumentException("EXACTLY_ONE_FACE_REQUIRED");
        float[] vector = new float[SFaceEmbeddingCodec.DIMENSIONS];
        vector[photo[0]] = 5f;
        return SFaceEmbeddingCodec.encode(vector);
    }

    private FaceRegistrationService service(boolean matched) {
        return new FaceRegistrationService(vault, FaceRegistrationServiceTest::template,
                (stored, frame) -> new FaceRecognitionResult(matched, false, "TEST"), MODEL);
    }

    private static List<byte[]> photos(int... people) {
        return Arrays.stream(people).mapToObj(person -> new byte[]{(byte) person}).toList();
    }

    @Test void consentToTheCurrentNoticeIsRequired() {
        assertThrows(IllegalArgumentException.class, () -> service(true).register(7, false, POLICY, photos(1, 1, 1)));
        assertThrows(IllegalArgumentException.class, () -> service(true).register(7, true, "old", photos(1, 1, 1)));
        verify(vault, never()).enrollForSelf(any(), anyLong(), anyBoolean(), any(), any(), any());
    }

    @Test void threePhotosOfTheSamePersonAreRequired() {
        assertThrows(IllegalArgumentException.class, () -> service(true).register(7, true, POLICY, photos(1, 1)));
        assertThrows(IllegalArgumentException.class, () -> service(true).register(7, true, POLICY, photos(1, 1, 2)));
        assertEquals("Each photo must show exactly one clear face.", assertThrows(IllegalArgumentException.class,
                () -> service(true).register(7, true, POLICY, photos(1, 0, 1))).getMessage());
        verify(vault, never()).enrollForSelf(any(), anyLong(), anyBoolean(), any(), any(), any());
    }

    @Test void registeringTwiceIsRefused() {
        when(vault.isEnrolledForSelf(7L, 7L)).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> service(true).register(7, true, POLICY, photos(1, 1, 1)));
    }

    @Test void savesOneTemplateForTheSignedInEmployeeThenWipesIt() {
        ArgumentCaptor<byte[]> saved = ArgumentCaptor.forClass(byte[].class);
        service(true).register(7, true, POLICY, photos(3, 3, 3));
        verify(vault).enrollForSelf(eq(7L), eq(7L), eq(true), eq(POLICY), eq(MODEL), saved.capture());
        assertArrayEquals(new byte[saved.getValue().length], saved.getValue());
    }

    @Test void testMatchReportsTheEngineAnswerAndWipesTheTemplate() {
        byte[] stored = {1, 2, 3};
        when(vault.openTemplateForSelf(7L, 7L, MODEL)).thenReturn(stored);
        assertTrue(service(true).testMatch(7, new byte[]{1}));
        assertArrayEquals(new byte[3], stored);
        assertFalse(service(false).testMatch(7, new byte[]{1}));
    }

    @Test void scoreMatchNeedsEveryPhotoAboveTheThreshold() {
        float[] own = new float[SFaceEmbeddingCodec.DIMENSIONS];
        own[3] = 1f;
        when(vault.openTemplateForSelf(7L, 7L, MODEL)).thenAnswer(call -> SFaceEmbeddingCodec.encode(own));
        FaceRegistrationService.MatchScore same = service(true).scoreMatch(7, photos(3, 3, 3), 0.5);
        assertTrue(same.matched());
        assertEquals(1.0, same.lowestScore(), 0.001);
        FaceRegistrationService.MatchScore oneOther = service(true).scoreMatch(7, photos(3, 4, 3), 0.5);
        assertFalse(oneOther.matched());
        assertEquals(0.0, oneOther.lowestScore(), 0.001);
        assertThrows(IllegalArgumentException.class, () -> service(true).scoreMatch(7, photos(3, 3, 3, 3), 0.5));
    }
    @Test void alteredOrMissingModelFilesAreRejected() throws Exception {
        Path file = Files.createTempFile("model", ".onnx");
        try {
            Files.write(file, new byte[]{1});
            assertThrows(IllegalStateException.class, () -> FaceModelFiles.requireDigest(file, FaceModelFiles.RECOGNIZER_SHA256));
        } finally { Files.delete(file); }
        assertThrows(IllegalStateException.class, () -> FaceModelFiles.requireDigest(file, FaceModelFiles.RECOGNIZER_SHA256));
    }
}
