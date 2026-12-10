package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.AiKnowledgeChunk;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

class AiMariaDbVectorStoreTest {

    @Test
    void embeddingModelsUseSeparateTables() {

        assertEquals(512,
            AiMariaDbVectorStore.dimensions(
                "jina-embeddings-v3"));

        assertEquals(1024,
            AiMariaDbVectorStore.dimensions(
                "jina-embeddings-v5-omni-small"));

        assertNotEquals(
            AiMariaDbVectorStore.table(
                "jina-embeddings-v3"),
            AiMariaDbVectorStore.table(
                "jina-embeddings-v5-omni-small"));
    }

    @Test
    void unknownModelCannotSelectSqlTable() {

        assertThrows(IllegalArgumentException.class,
            ()->AiMariaDbVectorStore.table(
                "invalid-model"));
    }

    @Test
    void approvedCompanyDocumentIsEligible() {

        var row=new AiKnowledgeChunk();

        row.published=true;
        row.classification="COMPANY";
        row.externalProcessingApproved=true;

        assertTrue(AiMariaDbVectorStore.eligible(row));
    }

    @Test
    void restrictedDocumentsCannotBeIndexed() {

        var row=new AiKnowledgeChunk();

        row.published=true;
        row.classification="HR_RESTRICTED";
        row.externalProcessingApproved=true;

        assertFalse(AiMariaDbVectorStore.eligible(row));
    }

    @Test
    void unapprovedDocumentsCannotBeIndexed() {

        var row=new AiKnowledgeChunk();

        row.published=true;
        row.classification="COMPANY";
        row.externalProcessingApproved=false;

        assertFalse(AiMariaDbVectorStore.eligible(row));
    }

    @Test
    void unpublishedDocumentsCannotBeIndexed() {

        var row=new AiKnowledgeChunk();

        row.published=false;
        row.classification="COMPANY";
        row.externalProcessingApproved=true;

        assertFalse(AiMariaDbVectorStore.eligible(row));
    }

    @Test
    void wrongDimensionsAndInvalidNumbersAreRejected() {

        double[] values=new double[512];

        values[0]=1;

        assertTrue(
            AiMariaDbVectorStore.validVector(values,512));

        assertFalse(
            AiMariaDbVectorStore.validVector(values,1024));

        values[0]=Double.NaN;

        assertFalse(
            AiMariaDbVectorStore.validVector(values,512));
    }

    @Test
    void zeroVectorIsRejected() {

        assertFalse(
            AiMariaDbVectorStore.validVector(
                new double[1024],1024));
    }

    @Test
    void missingConnectionConfigurationIsRejected() {

        var adapter=new AiMariaDbVectorStore(
            new MockEnvironment());

        assertThrows(IllegalStateException.class,
            adapter::validateConfiguration);
    }

    @Test
    void rootDatabaseAccountIsRejected() {

        var env=new MockEnvironment()
            .withProperty(
                "bluethink.ai.mariadb-url",
                "jdbc:mariadb://localhost:3308/vector_db")
            .withProperty(
                "bluethink.ai.mariadb-username","root")
            .withProperty(
                "bluethink.ai.mariadb-password","synthetic");

        var adapter=new AiMariaDbVectorStore(env);

        assertThrows(IllegalStateException.class,
            adapter::validateConfiguration);
    }

    @Test
    void dedicatedConfigurationIsAccepted() {

        var env=new MockEnvironment()
            .withProperty(
                "bluethink.ai.mariadb-url",
                "jdbc:mariadb://localhost:3308/vector_db")
            .withProperty(
                "bluethink.ai.mariadb-username","vector_user")
            .withProperty(
                "bluethink.ai.mariadb-password","synthetic");

        var adapter=new AiMariaDbVectorStore(env);

        assertDoesNotThrow(
            adapter::validateConfiguration);
    }
}