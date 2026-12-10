package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.AiKnowledgeChunk;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.env.Environment;

import java.sql.*;
import java.util.*;

public final class AiMariaDbVectorStore {

    private static final Set<String> ROLES =
        Set.of("EMPLOYEE","MANAGER","HR","ADMIN");

    private final Environment env;

    private final ObjectMapper json =
        new ObjectMapper();

    public AiMariaDbVectorStore(Environment env) {
        this.env=Objects.requireNonNull(env);
    }

    public static int dimensions(String model) {
        return switch(model) {
            case "jina-embeddings-v3" -> 512;
            case "jina-embeddings-v5-omni-small" -> 1024;
            default -> throw new IllegalArgumentException(
                "Unsupported embedding model");
        };
    }

    static String table(String model) {
        return dimensions(model)==512
            ? "bluethink_vectors_v3"
            : "bluethink_vectors_v5";
    }

    private String model() {
        return env.getProperty(
            "bluethink.ai.jina-model",
            "jina-embeddings-v3");
    }

    public void validateConfiguration() {

        String url=env.getProperty(
            "bluethink.ai.mariadb-url","");

        String user=env.getProperty(
            "bluethink.ai.mariadb-username","");

        String password=env.getProperty(
            "bluethink.ai.mariadb-password","");

        if(!url.matches(
            "jdbc:mariadb://[A-Za-z0-9.-]+:[0-9]{1,5}/[A-Za-z0-9_]+")
            || user.isBlank()
            || password.isBlank()
            || "root".equalsIgnoreCase(user)) {

            throw new IllegalStateException(
                "Dedicated MariaDB vector configuration required");
        }

        dimensions(model());
    }

    private Connection connect() throws SQLException {

        validateConfiguration();

        Properties properties=new Properties();

        properties.setProperty("user",
            env.getRequiredProperty(
                "bluethink.ai.mariadb-username"));

        properties.setProperty("password",
            env.getRequiredProperty(
                "bluethink.ai.mariadb-password"));

        properties.setProperty("connectTimeout","3000");
        properties.setProperty("socketTimeout","8000");

        return DriverManager.getConnection(
            env.getRequiredProperty(
                "bluethink.ai.mariadb-url"),
            properties);
    }

    static boolean eligible(AiKnowledgeChunk row) {

        return row!=null
            && row.published
            && "COMPANY".equals(row.classification)
            && row.externalProcessingApproved;
    }

    static boolean validVector(
        double[] values,int expected) {

        if(values==null || values.length!=expected)
            return false;

        double norm=0;

        for(double value:values) {

            if(!Double.isFinite(value)
                || Math.abs(value)>Float.MAX_VALUE)
                return false;

            norm+=value*value;
        }

        return Double.isFinite(norm) && norm>0;
    }

    private IllegalStateException unavailable() {
        return new IllegalStateException(
            "MariaDB vector index temporarily unavailable");
    }

    public void ensureCollection() {

        String sql="SELECT id,embedding_model,"+
            "allowed_roles,embedding FROM "+
            table(model())+" WHERE 1=0";

        try(Connection connection=connect();
            PreparedStatement statement=
                connection.prepareStatement(sql)) {

            statement.setQueryTimeout(5);

            try(ResultSet ignored=
                statement.executeQuery()) {}

        } catch(SQLException failure) {
            throw unavailable();
        }
    }

    public void resetIndex() {

        String sql="DELETE FROM "+table(model());

        try(Connection connection=connect();
            PreparedStatement statement=
                connection.prepareStatement(sql)) {

            statement.setQueryTimeout(5);
            statement.executeUpdate();

        } catch(SQLException failure) {
            throw unavailable();
        }
    }

    public void upsert(List<AiKnowledgeChunk> rows) {

        if(rows==null || rows.size()>50)
            throw new IllegalArgumentException(
                "Invalid vector batch");

        if(rows.isEmpty()) return;

        String model=model();
        int expected=dimensions(model);

        String sql="INSERT INTO "+table(model)+
            " (id,source_id,embedding_model,"+
            "allowed_roles,embedding) VALUES "+
            "(?,?,?,?,VEC_FromText(?)) "+
            "ON DUPLICATE KEY UPDATE "+
            "source_id=VALUES(source_id),"+
            "embedding_model=VALUES(embedding_model),"+
            "allowed_roles=VALUES(allowed_roles),"+
            "embedding=VALUES(embedding)";

        try(Connection connection=connect()) {

            connection.setAutoCommit(false);

            try(PreparedStatement statement=
                connection.prepareStatement(sql)) {

                statement.setQueryTimeout(5);

                for(AiKnowledgeChunk row:rows) {

                    if(!eligible(row)
                        || !model.equals(row.embeddingModel))
                        throw new IllegalArgumentException(
                            "Unapproved or incompatible vector");

                    double[] values=json.readValue(
                        row.embedding,double[].class);

                    if(!validVector(values,expected))
                        throw new IllegalArgumentException(
                            "Invalid stored vector");

                    UUID.fromString(row.id);
                    UUID.fromString(row.sourceId);

                    statement.setString(1,row.id);
                    statement.setString(2,row.sourceId);
                    statement.setString(3,model);
                    statement.setString(4,row.allowedRoles);

                    statement.setString(5,
                        json.writeValueAsString(values));

                    statement.addBatch();
                }

                statement.executeBatch();

                connection.commit();

            } catch(Exception failure) {

                connection.rollback();

                throw unavailable();
            }

        } catch(SQLException failure) {
            throw unavailable();
        }
    }

    /**
     * Returns candidate IDs only.
     * Every result must be reauthorized in MySQL.
     */
    public List<String> queryIds(
        double[] vector,String role,String model) {

        if(!ROLES.contains(role)
            || !model().equals(model)
            || !validVector(vector,dimensions(model)))
            throw new IllegalArgumentException(
                "Invalid vector search");

        String sql="SELECT id FROM "+table(model)+
            " WHERE embedding_model=? "+
            "AND allowed_roles LIKE ? "+
            "ORDER BY VEC_DISTANCE_COSINE("+
            "embedding,VEC_FromText(?)) "+
            "LIMIT 100";

        try(Connection connection=connect();
            PreparedStatement statement=
                connection.prepareStatement(sql)) {

            statement.setQueryTimeout(5);

            statement.setString(1,model);
            statement.setString(2,"%|"+role+"|%");

            statement.setString(3,
                json.writeValueAsString(vector));

            List<String> result=new ArrayList<>();

            try(ResultSet rows=statement.executeQuery()) {

                while(rows.next()) {

                    String id=rows.getString(1);

                    UUID.fromString(id);

                    result.add(id);
                }
            }

            return List.copyOf(result);

        } catch(Exception failure) {
            throw unavailable();
        }
    }

    public void deleteSource(String sourceId) {

        UUID.fromString(sourceId);

        try(Connection connection=connect()) {

            connection.setAutoCommit(false);

            try {

                for(String table:List.of(
                    "bluethink_vectors_v3",
                    "bluethink_vectors_v5")) {

                    try(PreparedStatement statement=
                        connection.prepareStatement(
                            "DELETE FROM "+table+
                            " WHERE source_id=?")) {

                        statement.setQueryTimeout(5);
                        statement.setString(1,sourceId);

                        statement.executeUpdate();
                    }
                }

                connection.commit();

            } catch(SQLException failure) {

                connection.rollback();

                throw unavailable();
            }

        } catch(SQLException failure) {
            throw unavailable();
        }
    }
}