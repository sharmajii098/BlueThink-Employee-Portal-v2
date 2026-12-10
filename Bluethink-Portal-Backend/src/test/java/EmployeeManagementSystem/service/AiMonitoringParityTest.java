package EmployeeManagementSystem.service;

import EmployeeManagementSystem.controller.AiActionController;
import EmployeeManagementSystem.repository.AiAuditRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiMonitoringParityTest {

    private AiRequestDiagnostics.OperationStats stats(
        AiRequestDiagnostics diagnostics,
        AiRequestDiagnostics.Operation operation) {

        return diagnostics.snapshot().operations()
            .stream()
            .filter(s->s.operation()==operation)
            .findFirst()
            .orElseThrow();
    }

    @Test
    void diagnosticSamplesRemainBounded() {

        var diagnostics=new AiRequestDiagnostics();

        for(int i=0;i<1100;i++) {

            diagnostics.record(
                AiRequestDiagnostics.Operation.CHAT,
                AiRequestDiagnostics.Outcome.SUCCESS,
                AiRequestDiagnostics.start());
        }

        var result=stats(
            diagnostics,
            AiRequestDiagnostics.Operation.CHAT);

        assertEquals(1100,result.requests());
        assertEquals(1100,result.success());
        assertEquals(1024,result.latencySamples());
        assertEquals(1024,
            diagnostics.snapshot().maxSamplesPerOperation());
    }

    @Test
    void recentEndpointIsInstrumented() {

        var actions=mock(AiActionService.class);

        when(actions.recentActions())
            .thenReturn(List.of());

        var diagnostics=new AiRequestDiagnostics();

        var controller=new AiActionController(
            actions,diagnostics);

        assertEquals(200,
            controller.recent().getStatusCode().value());

        var result=stats(
            diagnostics,
            AiRequestDiagnostics.Operation.RECENT);

        assertEquals(1,result.requests());
        assertEquals(1,result.success());
    }

    @Test
    void diagnosticsDenialIsRecorded() {

        var actions=mock(AiActionService.class);

        doThrow(new AccessDeniedException("Denied"))
            .when(actions).requireAdminForDiagnostics();

        var diagnostics=new AiRequestDiagnostics();

        var controller=new AiActionController(
            actions,diagnostics);

        assertThrows(
            AccessDeniedException.class,
            controller::diagnostics);

        var result=stats(
            diagnostics,
            AiRequestDiagnostics.Operation.DIAGNOSTICS);

        assertEquals(1,result.requests());
        assertEquals(1,result.denied());
        assertEquals(0,result.success());
    }

    @Test
    void auditStorageFailureDoesNotEscape() {

        var repo=mock(AiAuditRepository.class);

        var manager=mock(
            PlatformTransactionManager.class);

        when(manager.getTransaction(any()))
            .thenReturn(new SimpleTransactionStatus());

        when(repo.saveAndFlush(any()))
            .thenThrow(new IllegalStateException(
                "Synthetic database failure"));

        var audit=new AiAuditService(repo,manager);

        assertEquals(0,
            audit.auditWriteFailuresSinceStart());

        assertDoesNotThrow(
            ()->audit.record(
                "ACTION_CONFIRM_TEST","SUCCESS"));

        assertEquals(1,
            audit.auditWriteFailuresSinceStart());

        verify(manager).rollback(any());
    }
}