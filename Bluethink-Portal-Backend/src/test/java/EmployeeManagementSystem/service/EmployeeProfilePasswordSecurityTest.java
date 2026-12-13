package EmployeeManagementSystem.service;
import EmployeeManagementSystem.entity.EmployeeProfile;
import EmployeeManagementSystem.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class EmployeeProfilePasswordSecurityTest {
    private final EmployeeProfileRepository repo = mock(EmployeeProfileRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String raw = "SyntheticOnly-Aa9!";
    private EmployeeProfileServiceImpl service() {
        var s = new EmployeeProfileServiceImpl(mock(SalaryRepository.class), mock(ProjectRepository.class));
        ReflectionTestUtils.setField(s, "employeeProfileRepository", repo);
        ReflectionTestUtils.setField(s, "profilePasswordEncoder", encoder);
        when(repo.save(any(EmployeeProfile.class))).thenAnswer(i -> i.getArgument(0));
        return s;
    }
    private EmployeeProfile profile() {
        var p = new EmployeeProfile(); p.setUserId("test-user"); p.setPassword(raw); return p;
    }
    private void assertHashed(EmployeeProfile p) {
        assertNotEquals(raw, p.getPassword()); assertTrue(encoder.matches(raw, p.getPassword()));
        verify(repo).save(p);
    }
    @Test void saveHashesRawPassword() { var s=service(); var p=profile(); s.saveEmployeeProfile(p); assertHashed(p); }
    @Test void registerHashesRawPassword() { var s=service(); var p=profile(); s.registerEmployee(p); assertHashed(p); }
    @Test void updateHashesRawPassword() { var s=service(); var p=profile(); when(repo.findById(1L)).thenReturn(Optional.of(p)); s.updateEmployeePassword(1L,raw); assertHashed(p); }
    @Test void passwordIsNotSerializedOrPrinted() throws Exception {
        var p=profile(); var mapper=new ObjectMapper();
        assertFalse(mapper.valueToTree(p).has("password"));
        assertFalse(p.toString().contains(raw));
        assertEquals(raw,mapper.readValue("{\"password\":\""+raw+"\"}",EmployeeProfile.class).getPassword());
    }
}