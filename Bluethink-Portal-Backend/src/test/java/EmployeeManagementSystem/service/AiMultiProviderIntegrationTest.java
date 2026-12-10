package EmployeeManagementSystem.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;

class AiMultiProviderIntegrationTest {

    static class MockProvider extends AiProviderClient {

        int calls;
        String endpoint;
        Object payload;

        MockProvider(MockEnvironment env) {
            super(env);
        }

        @Override
        protected JsonNode post(String endpoint,
                                String key,
                                Object body) {

            calls++;
            this.endpoint=endpoint;
            this.payload=body;

            try {
                return new ObjectMapper().readTree(
                    "{\"choices\":[{\"message\":{\"content\":\"Verified test answer\"}}]}"
                );
            } catch(Exception e) {
                throw new AssertionError(e);
            }
        }
    }

    private MockEnvironment settings(String provider,
                                     boolean approved) {
        return new MockEnvironment()
            .withProperty("bluethink.ai.provider",provider)
            .withProperty("bluethink.ai.external-data-approved",
                          Boolean.toString(approved))
            .withProperty("bluethink.ai.groq-key","mock-key")
            .withProperty("bluethink.ai.openai-key","mock-key")
            .withProperty("bluethink.ai.openai-model","test-model");
    }

    @Test
    void groqRemainsSupported() {
        var client=new MockProvider(settings("groq",true));

        client.validateConfiguration();

        assertEquals("Verified test answer",
            client.complete("Answer approved policy questions.",
                            "Explain annual leave."));

        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            client.endpoint);

        assertEquals(1,client.calls);
    }

    @Test
    void openAiUsesDedicatedEndpoint() {
        var client=new MockProvider(settings("openai",true));

        assertEquals("Verified test answer",
            client.complete("Answer approved policy questions.",
                            "Explain annual leave."));

        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            client.endpoint);

        assertEquals(1,client.calls);
    }

    @Test
    void externalApprovalRequiredForBothProviders() {
        for(String provider : new String[]{"groq","openai"}) {
            var client=new MockProvider(settings(provider,false));

            assertThrows(RuntimeException.class,
                () -> client.complete("Answer approved policy questions.",
                                      "Explain annual leave."));

            assertEquals(0,client.calls);
        }
    }

    @Test
    void missingOpenAiCredentialsCannotFallback() {
        var env=settings("openai",true);
        env.setProperty("bluethink.ai.openai-key","");

        var client=new MockProvider(env);

        assertThrows(RuntimeException.class,
            () -> client.complete("Answer approved policy questions.",
                                  "Explain annual leave."));

        assertEquals(0,client.calls);
    }

    @Test
    void unknownProviderCannotMakeExternalRequest() {
        var client=new MockProvider(settings("unknown",true));

        assertThrows(RuntimeException.class,
            () -> client.complete("Answer approved policy questions.",
                                  "Explain annual leave."));

        assertEquals(0,client.calls);
    }

    @Test
    void openAiPreservesSecurityInstructions() {
        var client=new MockProvider(settings("openai",true));

        client.complete("Answer approved policy questions.",
                        "Explain annual leave.");

        assertNotNull(client.payload);
        assertTrue(client.payload.toString()
            .contains("SECURITY RULES:"));
    }

    @Test
    void missingOpenAiModelCannotFallback() {
        var env=settings("openai",true);
        env.setProperty("bluethink.ai.openai-model","");

        var client=new MockProvider(env);

        assertThrows(RuntimeException.class,
            () -> client.complete("Answer approved policy questions.",
                                  "Explain annual leave."));

        assertEquals(0,client.calls);
    }
}