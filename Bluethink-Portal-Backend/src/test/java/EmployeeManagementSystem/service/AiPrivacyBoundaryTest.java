package EmployeeManagementSystem.service;

import EmployeeManagementSystem.aiservice.AiPrivacyGuard;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AiPrivacyBoundaryTest {

    @Test
    void safeDocumentPassagesAreAccepted() {
        assertDoesNotThrow(() ->
            AiKnowledgeService.validateExternalPassages(
                List.of("Annual leave policy.",
                        "Working hours and attendance.")));
    }

    @Test
    void sensitiveLaterPassageRejectsDocument() {
        assertThrows(
            AiPrivacyGuard.PrivacyRejectedException.class,
            () -> AiKnowledgeService.validateExternalPassages(
                List.of("Annual leave policy.",
                        "Contact test@example.com")));
    }

    @Test
    void emptyDocumentIsRejected() {
        assertThrows(RuntimeException.class,
            () -> AiKnowledgeService
                .validateExternalPassages(List.of()));
    }

    @Test
    void repeatedPrivacyDenialsDoNotOpenCircuit() {

        var breaker=new AiModelCircuitBreaker(2,30);

        for(int i=0;i<5;i++){
            assertThrows(
                AiPrivacyGuard.PrivacyRejectedException.class,
                () -> breaker.execute(() -> {
                    AiPrivacyGuard.requireSafe(
                        "Contact test@example.com");
                    return "unexpected";
                }));
        }

        assertEquals("CLOSED",breaker.snapshot().state());
        assertEquals(0,
            breaker.snapshot().consecutiveFailures());
    }

    @Test
    void realModelFailuresStillOpenCircuit() {

        var breaker=new AiModelCircuitBreaker(2,30);

        for(int i=0;i<2;i++){
            assertThrows(RuntimeException.class,
                () -> breaker.execute(() -> {
                    throw new IllegalStateException(
                        "Synthetic provider failure");
                }));
        }

        assertEquals("OPEN",breaker.snapshot().state());
    }

    @Test
    void successfulWorkStillPassesThroughCircuit() {
        var breaker=new AiModelCircuitBreaker(2,30);

        assertEquals("OK",
            breaker.execute(() -> "OK"));

        assertEquals("CLOSED",breaker.snapshot().state());
    }
}