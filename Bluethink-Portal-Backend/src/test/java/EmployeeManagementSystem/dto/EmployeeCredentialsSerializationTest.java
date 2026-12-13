package EmployeeManagementSystem.dto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class EmployeeCredentialsSerializationTest {
    @Test void passwordIsNotSerialized() throws Exception {
        var dto = new EmployeeCredentialsDTO();
        dto.setUserId("test-user");
        dto.setPassword("synthetic-test-value");
        var json = new ObjectMapper().valueToTree(dto);
        assertFalse(json.has("password"));
        assertEquals("test-user", json.get("userId").asText());
    }
}