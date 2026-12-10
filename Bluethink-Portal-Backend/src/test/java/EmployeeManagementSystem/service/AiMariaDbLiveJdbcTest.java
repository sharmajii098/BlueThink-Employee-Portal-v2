package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.AiKnowledgeChunk;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@org.junit.jupiter.api.condition.EnabledIfSystemProperty(
    named = "bluethink.test.mariadb.live",
    matches = "true"
)
class AiMariaDbLiveJdbcTest {

    private static final ObjectMapper JSON =
        new ObjectMapper();

    private String required(String name) {

        String value=System.getenv(name);

        assertNotNull(value,
            "Missing isolated integration environment");

        assertFalse(value.isBlank());

        return value;
    }

    private AiQdrantVectorStore store(String model) {

        String url=required("F49_JDBC_URL");

        assertTrue(url.matches(
            "jdbc:mariadb://127\\.0\\.0\\.1:[0-9]+/f49_test"));

        var env=new MockEnvironment()
            .withProperty(
                "bluethink.ai.vector-store","mariadb")
            .withProperty(
                "bluethink.ai.jina-model",model)
            .withProperty(
                "bluethink.ai.mariadb-url",url)
            .withProperty(
                "bluethink.ai.mariadb-username",
                required("F49_JDBC_USER"))
            .withProperty(
                "bluethink.ai.mariadb-password",
                required("F49_JDBC_PASSWORD"));

        var store=new AiQdrantVectorStore(env);

        store.validate();
        store.ensureCollection();

        assertEquals(
            "mariadb",store.configuredBackend());

        return store;
    }

    private double[] vector(int dimensions,int position) {

        double[] vector=new double[dimensions];

        vector[position]=1;

        return vector;
    }

    private AiKnowledgeChunk row(
        String model,int dimensions,
        int position,String roles) throws Exception {

        var row=new AiKnowledgeChunk();

        row.id=UUID.randomUUID().toString();
        row.sourceId=UUID.randomUUID().toString();
        row.embeddingModel=model;
        row.allowedRoles=roles;
        row.published=true;
        row.classification="COMPANY";
        row.externalProcessingApproved=true;

        row.embedding=JSON.writeValueAsString(
            vector(dimensions,position));

        return row;
    }

    @Test
    void v3InsertionSearchAndRoleFiltering()
        throws Exception {

        String model="jina-embeddings-v3";

        var store=store(model);
        store.resetIndex();

        var employee=row(
            model,512,0,"|EMPLOYEE|");

        var manager=row(
            model,512,1,"|MANAGER|");

        store.upsert(List.of(employee,manager));

        assertEquals(
            List.of(employee.id),
            store.queryIds(
                vector(512,0),"EMPLOYEE",model));

        assertEquals(
            List.of(manager.id),
            store.queryIds(
                vector(512,1),"MANAGER",model));

        assertTrue(store.queryIds(
            vector(512,0),"HR",model).isEmpty());
    }

    @Test
    void v5CosineRankingWorks() throws Exception {

        String model="jina-embeddings-v5-omni-small";

        var store=store(model);
        store.resetIndex();

        var first=row(
            model,1024,0,"|EMPLOYEE|");

        var second=row(
            model,1024,1,"|EMPLOYEE|");

        store.upsert(List.of(second,first));

        var ids=store.queryIds(
            vector(1024,0),"EMPLOYEE",model);

        assertEquals(2,ids.size());
        assertEquals(first.id,ids.get(0));
    }

    @Test
    void duplicateIdUpdatesExistingVector()
        throws Exception {

        String model="jina-embeddings-v3";

        var store=store(model);
        store.resetIndex();

        var row=row(model,512,0,"|EMPLOYEE|");

        store.upsert(List.of(row));

        row.allowedRoles="|ADMIN|";

        row.embedding=JSON.writeValueAsString(
            vector(512,1));

        store.upsert(List.of(row));

        assertTrue(store.queryIds(
            vector(512,1),"EMPLOYEE",model).isEmpty());

        assertEquals(
            List.of(row.id),
            store.queryIds(
                vector(512,1),"ADMIN",model));
    }

    @Test
    void sourceDeletionRemovesMatchingVectors()
        throws Exception {

        String model="jina-embeddings-v5-omni-small";

        var store=store(model);
        store.resetIndex();

        var first=row(
            model,1024,0,"|EMPLOYEE|");

        var second=row(
            model,1024,1,"|EMPLOYEE|");

        store.upsert(List.of(first,second));

        store.deleteSource(first.sourceId);

        assertEquals(
            List.of(second.id),
            store.queryIds(
                vector(1024,1),"EMPLOYEE",model));
    }

    @Test
    void invalidBatchLeavesNoInsertedRows()
        throws Exception {

        String model="jina-embeddings-v3";

        var store=store(model);
        store.resetIndex();

        var valid=row(
            model,512,0,"|EMPLOYEE|");

        var invalid=row(
            model,512,1,"|EMPLOYEE|");

        invalid.externalProcessingApproved=false;

        assertThrows(IllegalStateException.class,
            ()->store.upsert(List.of(valid,invalid)));

        assertTrue(store.queryIds(
            vector(512,0),"EMPLOYEE",model).isEmpty());
    }

    @Test
    void restrictedDocumentCannotEnterIndex()
        throws Exception {

        String model="jina-embeddings-v5-omni-small";

        var store=store(model);
        store.resetIndex();

        var restricted=row(
            model,1024,0,"|HR|");

        restricted.classification="HR_RESTRICTED";

        assertThrows(IllegalStateException.class,
            ()->store.upsert(List.of(restricted)));

        assertTrue(store.queryIds(
            vector(1024,0),"HR",model).isEmpty());
    }

    @Test
    void modelIndexesRemainIndependent()
        throws Exception {

        String v3="jina-embeddings-v3";
        String v5="jina-embeddings-v5-omni-small";

        var store3=store(v3);
        var store5=store(v5);

        store3.resetIndex();
        store5.resetIndex();

        var row3=row(v3,512,0,"|ADMIN|");
        var row5=row(v5,1024,0,"|ADMIN|");

        store3.upsert(List.of(row3));
        store5.upsert(List.of(row5));

        store3.resetIndex();

        assertTrue(store3.queryIds(
            vector(512,0),"ADMIN",v3).isEmpty());

        assertEquals(
            List.of(row5.id),
            store5.queryIds(
                vector(1024,0),"ADMIN",v5));
    }

    @Test
    void indexResetAndRepopulationWork()
        throws Exception {

        String model="jina-embeddings-v5-omni-small";

        var store=store(model);
        store.resetIndex();

        var row=row(
            model,1024,0,"|EMPLOYEE|");

        store.upsert(List.of(row));

        store.resetIndex();

        assertTrue(store.queryIds(
            vector(1024,0),"EMPLOYEE",model).isEmpty());

        store.upsert(List.of(row));

        assertEquals(
            List.of(row.id),
            store.queryIds(
                vector(1024,0),"EMPLOYEE",model));
    }
}