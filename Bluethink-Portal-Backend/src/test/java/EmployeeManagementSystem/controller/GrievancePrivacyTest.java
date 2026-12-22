package EmployeeManagementSystem.controller;

import EmployeeManagementSystem.entity.GrievanceCase;
import EmployeeManagementSystem.repository.EmployeeRepository;
import EmployeeManagementSystem.security.jwt.JwtUtil;
import EmployeeManagementSystem.service.GrievanceService;
import EmployeeManagementSystem.service.RequestScopeService;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GrievancePrivacyTest {
    private final GrievanceService service = mock(GrievanceService.class);
    private final JwtUtil jwt = mock(JwtUtil.class);
    private final GrievanceController controller = new GrievanceController(service, jwt, mock(EmployeeRepository.class), mock(RequestScopeService.class));

    private String as(String user, String role) {
        when(jwt.extractUsername(user)).thenReturn(user);
        when(jwt.extractRole(user)).thenReturn("ROLE_" + role);
        return "Bearer " + user;
    }

    private GrievanceCase raisedBy(String user) {
        GrievanceCase g = new GrievanceCase();
        g.setId(5L);
        g.setUserId(user);
        when(service.get(5L)).thenReturn(g);
        return g;
    }

    @Test void managerCannotOpenEditReviewOrCommentOnATeamMembersGrievance() {
        raisedBy("EMP0004");
        String manager = as("EMP0003", "MANAGER");
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.get(5L, manager)).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.update(5L, manager, new GrievanceCase())).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.review(5L, manager, Map.of("status", "CLOSED"))).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> controller.comment(5L, manager, Map.of("comment", "x"))).getStatusCode().value());
        verify(service, never()).update(anyLong(), any(), anyString(), anyBoolean());
        verify(service, never()).review(anyLong(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test void ownerAndHrCanOpenIt() {
        GrievanceCase g = raisedBy("EMP0004");
        assertSame(g, controller.get(5L, as("EMP0004", "EMPLOYEE")));
        assertSame(g, controller.get(5L, as("EMP0002", "HR")));
    }
}