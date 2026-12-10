package EmployeeManagementSystem.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AiJinaModelCompatibilityTest {

    private MockEnvironment environment(String model) {

        return new MockEnvironment()
            .withProperty(
                "bluethink.ai.provider","groq")
            .withProperty(
                "bluethink.ai.external-data-approved","true")
            .withProperty(
                "bluethink.ai.knowledge-enabled","true")
            .withProperty(
                "bluethink.ai.groq-key","synthetic-key")
            .withProperty(
                "bluethink.ai.jina-key","synthetic-key")
            .withProperty(
                "bluethink.ai.vector-store","mysql")
            .withProperty(
                "bluethink.ai.jina-model",model);
    }

    private static class Client extends AiProviderClient {

        int calls;
        int requestedDimensions;
        int responseDimensions;
        String requestedModel;

        Client(MockEnvironment env) {
            super(env);
        }

        @Override
        protected JsonNode post(
            String endpoint,String key,Object body) {

            calls++;

            Map<?,?> payload=(Map<?,?>)body;

            requestedDimensions=
                ((Number)payload.get("dimensions")).intValue();

            requestedModel=(String)payload.get("model");

            int dimensions=responseDimensions==0
                ? requestedDimensions : responseDimensions;

            var result=new ObjectMapper()
                .createObjectNode();

            var row=result.putArray("data").addObject();

            row.put("index",0);

            var vector=row.putArray("embedding");

            vector.add(1.0);

            for(int i=1;i<dimensions;i++)
                vector.add(0.0);

            return result;
        }
    }

    @Test
    void existingV3Retains512Dimensions() {

        var client=new Client(
            environment("jina-embeddings-v3"));

        assertEquals(512,client.embeddingDimensions());

        assertEquals(512,client.embed(
            List.of("Synthetic policy"),false)
            .get(0).length);

        assertEquals(512,client.requestedDimensions);
    }

    @Test
    void v5Supports1024Dimensions() {

        var client=new Client(
            environment("jina-embeddings-v5-omni-small"));

        assertEquals(1024,client.embeddingDimensions());

        assertEquals(1024,client.embed(
            List.of("Synthetic policy"),false)
            .get(0).length);

        assertEquals(1024,client.requestedDimensions);

        assertEquals(
            "jina-embeddings-v5-omni-small",
            client.requestedModel);
    }

    @Test
    void wrongDimensionResponseIsRejected() {

        var client=new Client(
            environment("jina-embeddings-v5-omni-small"));

        client.responseDimensions=512;

        assertThrows(RuntimeException.class,
            ()->client.embed(
                List.of("Synthetic policy"),true));
    }

    @Test
    void v5CannotUseExisting512QdrantConfiguration() {

        var env=environment(
            "jina-embeddings-v5-omni-small")
            .withProperty(
                "bluethink.ai.vector-store","qdrant");

        var client=new Client(env);

        assertThrows(IllegalStateException.class,
            client::validateConfiguration);

        assertThrows(IllegalStateException.class,
            ()->client.embed(
                List.of("Synthetic policy"),false));

        assertEquals(0,client.calls);
    }

    @Test
    void v3RemainsCompatibleWithQdrant() {

        var env=environment("jina-embeddings-v3")
            .withProperty(
                "bluethink.ai.vector-store","qdrant");

        var client=new Client(env);

        assertDoesNotThrow(
            client::validateConfiguration);

        assertEquals(512,client.embeddingDimensions());
    }

    @Test
    void unknownModelsAreRejected() {

        var client=new Client(
            environment("unsupported-model"));

        assertThrows(IllegalStateException.class,
            client::validateConfiguration);

        assertEquals(0,client.calls);
    }

    @Test
    void v5StillRequiresPrivacyApproval() {

        var client=new Client(
            environment("jina-embeddings-v5-omni-small"));

        assertThrows(RuntimeException.class,
            ()->client.embed(
                List.of("Contact test@example.com"),false));

        assertEquals(0,client.calls);
    }
}