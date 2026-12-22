package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.OfficeLocation;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.*;

class PunchLocationPolicyTest {
    private final GeofenceService geofence = mock(GeofenceService.class);

    private PunchLocationPolicy policy(boolean enabled, double distanceMetres) {
        OfficeLocation office = new OfficeLocation();
        office.setAllowedRadius(200.0);
        when(geofence.getOffice()).thenReturn(office);
        when(geofence.getDistance(anyDouble(), anyDouble())).thenReturn(distanceMetres);
        return new PunchLocationPolicy(geofence, enabled);
    }

    private static Map<String, Object> office(Double accuracy) {
        Map<String, Object> body = new HashMap<>();
        body.put("workMode", "OFFICE");
        body.put("latitude", 28.6);
        body.put("longitude", 77.2);
        body.put("accuracy", accuracy);
        return body;
    }

    private static HttpStatus status(Runnable r) {
        return (HttpStatus) assertThrows(ResponseStatusException.class, r::run).getStatusCode();
    }

    @Test void switchedOffChecksNothing() {
        policy(false, 99_000).requireOfficeLocation(Map.of("workMode", "OFFICE"));
        verifyNoInteractions(geofence);
    }

    @Test void workFromHomeIsNotLocated() {
        policy(true, 99_000).requireOfficeLocation(Map.of("workMode", "WFH"));
        verifyNoInteractions(geofence);
    }

    @Test void insideTheOfficePasses() {
        assertDoesNotThrow(() -> policy(true, 50).requireOfficeLocation(office(30.0)));
    }

    @Test void farFromTheOfficeIsRefused() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> policy(true, 5_400).requireOfficeLocation(office(30.0)));
        assertEquals(HttpStatus.FORBIDDEN, e.getStatusCode());
        assertTrue(e.getReason().contains("5.4 km"));
    }

    @Test void nearTheEdgeAsksToRetry() {
        assertEquals(HttpStatus.BAD_REQUEST, status(() -> policy(true, 190).requireOfficeLocation(office(40.0))));
    }

    @Test void missingOrVagueLocationIsRefused() {
        assertEquals(HttpStatus.BAD_REQUEST, status(() -> policy(true, 50).requireOfficeLocation(Map.of("workMode", "OFFICE"))));
        assertEquals(HttpStatus.BAD_REQUEST, status(() -> policy(true, 50).requireOfficeLocation(office(900.0))));
        assertEquals(HttpStatus.BAD_REQUEST, status(() -> policy(true, 50).requireOfficeLocation(null)));
    }

    @Test void officeNotSetUpIsReportedClearly() {
        when(geofence.getOffice()).thenThrow(new IllegalStateException("not configured"));
        PunchLocationPolicy p = new PunchLocationPolicy(geofence, true);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, status(() -> p.requireOfficeLocation(office(30.0))));
    }
}
