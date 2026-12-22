package EmployeeManagementSystem.faceattendance;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FacePunchServiceTest {
    private static final String MODEL = "0".repeat(64);
    private static final String TOKEN = "A".repeat(43);
    private final FacePunchChallengeService challenges = mock(FacePunchChallengeService.class);
    private final FaceEnrollmentVault vault = mock(FaceEnrollmentVault.class);
    private final FaceFrameAnalyzer analyzer = mock(FaceFrameAnalyzer.class);
    private final FaceLivenessRules.Settings settings =
            new FaceLivenessRules.Settings(0.5, 0.3, 0.12, 0.2, FaceLivenessRules.PadMode.SCORE, 0.5);
    private final FacePunchService service = new FacePunchService(challenges, vault, analyzer, MODEL, settings);

    private static float[] unit(int index) {
        float[] v = new float[SFaceEmbeddingCodec.DIMENSIONS];
        v[index] = 1f;
        return v;
    }

    private static List<byte[]> photos(int count) {
        List<byte[]> list = new ArrayList<>();
        for (int i = 0; i < count; i++) list.add(new byte[]{(byte) i});
        return list;
    }

    @Test void anExpiredOrReusedChallengeFailsWithoutLookingAtThePhotos() {
        when(challenges.consumeForSelf(7L, 7L, FacePunchAction.PUNCH_IN, TOKEN)).thenReturn(false);
        FaceLivenessRules.Decision d = service.verify(7, FacePunchAction.PUNCH_IN, TOKEN, photos(5));
        assertFalse(d.passed());
        assertEquals("CHALLENGE_EXPIRED", d.reason());
        verifyNoInteractions(analyzer);
        verify(vault, never()).openTemplateForSelf(anyLong(), anyLong(), anyString());
    }

    @Test void theRegisteredPersonTurningTheChosenWayPasses() {
        FaceLivenessRules.Turn turn = FaceLivenessRules.Turn.forToken(TOKEN);
        when(challenges.consumeForSelf(7L, 7L, FacePunchAction.PUNCH_IN, TOKEN)).thenReturn(true);
        when(vault.openTemplateForSelf(7L, 7L, MODEL)).thenAnswer(call -> SFaceEmbeddingCodec.encode(unit(3)));
        double turned = 0.3 * turn.sign();
        when(analyzer.analyze(any())).thenAnswer(call -> {
            byte index = ((byte[]) call.getArgument(0))[0];
            double yaw = index == 2 ? turned : 0.0;
            return new FaceFrameAnalysis(SFaceEmbeddingCodec.encode(unit(3)), yaw, 0.9);
        });
        FaceLivenessRules.Decision d = service.verify(7, FacePunchAction.PUNCH_IN, TOKEN, photos(5));
        assertTrue(d.passed(), d.message());
        assertEquals(1.0, d.bestCentreMatch(), 1e-6);
    }

    @Test void moreThanOneFaceInAPhotoFails() {
        when(vault.openTemplateForSelf(7L, 7L, MODEL)).thenAnswer(call -> SFaceEmbeddingCodec.encode(unit(3)));
        when(analyzer.analyze(any())).thenThrow(new IllegalArgumentException("EXACTLY_ONE_FACE_REQUIRED"));
        FaceLivenessRules.Decision d = service.practice(7, FaceLivenessRules.Turn.LEFT, photos(5));
        assertEquals("ONE_FACE", d.reason());
    }

    @Test void antiSpoofRequiredWithoutTheModelStopsStartup() {
        when(analyzer.antiSpoofAvailable()).thenReturn(false);
        FaceLivenessRules.Settings required =
                new FaceLivenessRules.Settings(0.5, 0.3, 0.12, 0.2, FaceLivenessRules.PadMode.REQUIRED, 0.5);
        assertThrows(IllegalStateException.class, () -> new FacePunchService(challenges, vault, analyzer, MODEL, required));
    }
}
