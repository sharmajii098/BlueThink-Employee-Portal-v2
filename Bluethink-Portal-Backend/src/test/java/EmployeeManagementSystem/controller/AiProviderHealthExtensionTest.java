package EmployeeManagementSystem.controller;

import EmployeeManagementSystem.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiProviderHealthExtensionTest {

    @Test
    void healthReportsSelectedProviderWithoutLiveProbe() {

        var actions=mock(AiActionService.class);

        var controller=new AiModelHealthController(
            actions,
            new AiModelCircuitBreaker(3,30),
            new AiModelConcurrencyGate(4));

        var env=new MockEnvironment()
            .withProperty("bluethink.ai.provider","openai")
            .withProperty(
                "bluethink.ai.external-data-approved","false");

        var provider=spy(new AiProviderClient(env));

        ReflectionTestUtils.setField(
            controller,"provider",provider);

        var response=controller.modelHealth();
        var body=response.getBody();

        assertNotNull(body);
        assertEquals("openai",body.provider());
        assertFalse(body.externalProcessingApproved());
        assertFalse(body.knowledgeEnabled());
        assertFalse(body.liveProbePerformed());

        assertTrue(response.getHeaders()
            .getCacheControl().contains("no-store"));

        verify(actions).requireAdminForDiagnostics();

        verify(provider,never())
            .complete(anyString(),anyString());

        verify(provider,never())
            .embed(anyList(),anyBoolean());
    }

    @Test
    void unauthorizedHealthRequestIsRejected() {

        var actions=mock(AiActionService.class);

        doThrow(new org.springframework.security.access
            .AccessDeniedException("Denied"))
            .when(actions).requireAdminForDiagnostics();

        var controller=new AiModelHealthController(
            actions,
            new AiModelCircuitBreaker(3,30),
            new AiModelConcurrencyGate(4));

        assertThrows(
            org.springframework.security.access
                .AccessDeniedException.class,
            controller::modelHealth);
    }
}