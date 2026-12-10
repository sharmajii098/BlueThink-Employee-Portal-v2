package EmployeeManagementSystem.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AiJinaReliabilityTest {

    private MockEnvironment environment() {
        return new MockEnvironment()
            .withProperty("bluethink.ai.provider","groq")
            .withProperty("bluethink.ai.external-data-approved","true")
            .withProperty("bluethink.ai.knowledge-enabled","true")
            .withProperty("bluethink.ai.groq-key","synthetic-key")
            .withProperty("bluethink.ai.jina-key","synthetic-key");
    }

    private static class Client extends AiProviderClient {

        int jinaCalls;
        int groqCalls;
        boolean jinaFailure=true;

        Client(MockEnvironment environment) {
            super(environment);
        }

        @Override
        protected JsonNode post(
            String endpoint,String key,Object body) {

            var mapper=new ObjectMapper();

            if(endpoint.equals(
                "https://api.jina.ai/v1/embeddings")) {

                jinaCalls++;

                if(jinaFailure)
                    throw new IllegalStateException(
                        "Synthetic embedding failure");

                var result=mapper.createObjectNode();
                var row=result.putArray("data").addObject();
                row.put("index",0);
                var vector=row.putArray("embedding");

                vector.add(1.0);
                for(int i=1;i<512;i++) vector.add(0.0);

                return result;
            }

            groqCalls++;

            var result=mapper.createObjectNode();
            result.putArray("choices").addObject()
                .putObject("message")
                .put("content","Synthetic answer");

            return result;
        }
    }

    @Test
    void repeatedJinaFailuresOpenOnlyJinaCircuit() {

        var client=new Client(environment());

        for(int i=0;i<3;i++) {
            assertThrows(
                IllegalStateException.class,
                ()->client.embed(
                    List.of("Synthetic policy"),false));
        }

        assertEquals(
            "OPEN",client.jinaCircuitSnapshot().state());

        assertThrows(
            AiModelCircuitOpenException.class,
            ()->client.embed(
                List.of("Synthetic policy"),false));

        assertEquals(3,client.jinaCalls);

        assertEquals("Synthetic answer",
            client.complete(
                "Answer briefly.",
                "What is annual leave?"));

        assertEquals(1,client.groqCalls);
    }

    @Test
    void successfulJinaRequestClearsFailures() {

        var client=new Client(environment());

        assertThrows(
            IllegalStateException.class,
            ()->client.embed(
                List.of("Synthetic policy"),false));

        client.jinaFailure=false;

        assertEquals(
            512,
            client.embed(
                List.of("Synthetic policy"),false)
                .get(0).length);

        assertEquals(
            0,client.jinaCircuitSnapshot()
                .consecutiveFailures());

        assertEquals(
            "CLOSED",client.jinaCircuitSnapshot().state());
    }

    @Test
    void disabledKnowledgeDoesNotContactJina() {

        var env=environment().withProperty(
            "bluethink.ai.knowledge-enabled","false");

        var client=new Client(env);

        assertThrows(RuntimeException.class,
            ()->client.embed(
                List.of("Synthetic policy"),false));

        assertEquals(0,client.jinaCalls);

        assertEquals(
            0,client.jinaCircuitSnapshot()
                .consecutiveFailures());
    }

    @Test
    void privacyDenialDoesNotContactJina() {

        var client=new Client(environment());

        assertThrows(RuntimeException.class,
            ()->client.embed(
                List.of("Contact test@example.com"),false));

        assertEquals(0,client.jinaCalls);

        assertEquals(
            0,client.jinaCircuitSnapshot()
                .consecutiveFailures());
    }

    @Test
    void providerTimeoutsAreIndependent() {

        var env=environment()
            .withProperty(
                "bluethink.ai.cloud-timeout-seconds","35")
            .withProperty(
                "bluethink.ai.groq-timeout-seconds","20")
            .withProperty(
                "bluethink.ai.jina-timeout-seconds","55");

        var client=new Client(env);

        assertEquals(20,client.requestTimeoutSeconds(
            "https://api.groq.com/openai/v1/chat/completions"));

        assertEquals(55,client.requestTimeoutSeconds(
            "https://api.jina.ai/v1/embeddings"));
    }

    @Test
    void invalidJinaTimeoutIsRejected() {

        var env=environment()
            .withProperty(
                "bluethink.ai.jina-timeout-seconds","121");

        var client=new Client(env);

        assertThrows(
            IllegalStateException.class,
            client::validateConfiguration);
    }
}