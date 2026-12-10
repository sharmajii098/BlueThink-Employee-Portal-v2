package EmployeeManagementSystem.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

class AiProviderStartupTest {

    private MockEnvironment settings(String provider) {
        return new MockEnvironment()
            .withProperty("bluethink.ai.provider",provider)
            .withProperty(
                "bluethink.ai.external-data-approved","true");
    }

    @Test
    void groqRequiresOnlyGroqCredentials() {
        var env=settings("groq")
            .withProperty("bluethink.ai.groq-key","mock-key");

        assertDoesNotThrow(
            () -> new AiProviderClient(env)
                .validateConfiguration());
    }

    @Test
    void openAiDoesNotRequireGroqCredentials() {
        var env=settings("openai")
            .withProperty("bluethink.ai.openai-key","mock-key")
            .withProperty("bluethink.ai.openai-model","test-model");

        assertDoesNotThrow(
            () -> new AiProviderClient(env)
                .validateConfiguration());
    }

    @Test
    void openAiRequiresItsOwnCredentials() {
        var env=settings("openai")
            .withProperty("bluethink.ai.groq-key","mock-key")
            .withProperty("bluethink.ai.openai-model","test-model");

        assertThrows(IllegalStateException.class,
            () -> new AiProviderClient(env)
                .validateConfiguration());
    }

    @Test
    void openAiRequiresExplicitModel() {
        var env=settings("openai")
            .withProperty("bluethink.ai.openai-key","mock-key");

        assertThrows(IllegalStateException.class,
            () -> new AiProviderClient(env)
                .validateConfiguration());
    }

    @Test
    void disabledExternalProcessingNeedsNoCredentials() {
        for(String provider : new String[]{"groq","openai"}) {

            var env=settings(provider);

            env.setProperty(
                "bluethink.ai.external-data-approved","false");

            assertDoesNotThrow(
                () -> new AiProviderClient(env)
                    .validateConfiguration());
        }
    }

    @Test
    void knowledgeStillRequiresJinaCredentials() {
        var env=settings("openai")
            .withProperty("bluethink.ai.openai-key","mock-key")
            .withProperty("bluethink.ai.openai-model","test-model")
            .withProperty("bluethink.ai.knowledge-enabled","true");

        assertThrows(IllegalStateException.class,
            () -> new AiProviderClient(env)
                .validateConfiguration());

        env.setProperty(
            "bluethink.ai.jina-key","mock-key");

        assertDoesNotThrow(
            () -> new AiProviderClient(env)
                .validateConfiguration());
    }
}