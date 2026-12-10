package EmployeeManagementSystem.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AiMariaDbVectorWiringTest {

    private MockEnvironment environment() {

        return new MockEnvironment()
            .withProperty(
                "bluethink.ai.vector-store","mariadb")
            .withProperty(
                "bluethink.ai.mariadb-url",
                "jdbc:mariadb://localhost:3308/vector_db")
            .withProperty(
                "bluethink.ai.mariadb-username","vector_user")
            .withProperty(
                "bluethink.ai.mariadb-password","synthetic");
    }

    @Test
    void mysqlRemainsDefault() {

        var store=new AiQdrantVectorStore(
            new MockEnvironment());

        assertFalse(store.enabled());

        assertEquals(
            "mysql",store.configuredBackend());
    }

    @Test
    void mariaDbIsAnOptionalBackend() {

        var store=new AiQdrantVectorStore(
            environment());

        assertTrue(store.enabled());

        assertEquals(
            "mariadb",store.configuredBackend());

        assertDoesNotThrow(store::validate);
    }

    @Test
    void missingMariaDbCredentialsAreRejected() {

        var env=new MockEnvironment()
            .withProperty(
                "bluethink.ai.vector-store","mariadb");

        var store=new AiQdrantVectorStore(env);

        assertThrows(
            IllegalStateException.class,
            store::validate);
    }

    @Test
    void invalidVectorIsRejectedBeforeJdbcConnection() {

        var store=new AiQdrantVectorStore(
            environment());

        assertThrows(IllegalArgumentException.class,
            ()->store.queryIds(
                new double[12],
                "EMPLOYEE",
                "jina-embeddings-v3"));
    }

    @Test
    void invalidRoleIsRejectedBeforeJdbcConnection() {

        var store=new AiQdrantVectorStore(
            environment());

        double[] vector=new double[512];

        vector[0]=1;

        assertThrows(IllegalArgumentException.class,
            ()->store.queryIds(
                vector,
                "UNKNOWN",
                "jina-embeddings-v3"));
    }

    @Test
    void emptyMariaDbBatchNeedsNoConnection() {

        var store=new AiQdrantVectorStore(
            environment());

        assertDoesNotThrow(
            ()->store.upsert(List.of()));
    }

    @Test
    void jinaV5ConfigurationAcceptsMariaDb() {

        var env=environment()
            .withProperty(
                "bluethink.ai.jina-model",
                "jina-embeddings-v5-omni-small")
            .withProperty(
                "bluethink.ai.provider","groq");

        var client=new AiProviderClient(env);

        assertEquals(
            1024,client.embeddingDimensions());

        assertDoesNotThrow(
            client::validateConfiguration);
    }
}