package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.OfficeLocation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Map;

/**
 * Checks that a "Work From Office" punch-in comes from near the configured office, using the same
 * conservative rule as login: the whole GPS accuracy circle must be inside the office radius.
 * Work From Home punches are not located. Coordinates are only compared, never stored or logged.
 * Browser coordinates can be faked by a determined user, so this stops honest mistakes and casual
 * misuse; the face check and HR review cover the rest.
 */
@Component
public class PunchLocationPolicy {
    static final double MAX_ACCURACY_METRES = 150;

    private final GeofenceService geofence;
    private final boolean enabled;

    public PunchLocationPolicy(GeofenceService geofence,
                               @Value("${bluethink.attendance.office-punch-location-check:false}") boolean enabled) {
        this.geofence = geofence;
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void requireOfficeLocation(Map<String, Object> body) {
        if (!enabled) return;
        Object mode = body == null ? null : body.get("workMode");
        if (mode != null && "WFH".equals(String.valueOf(mode).trim().toUpperCase(Locale.ROOT))) return;

        Double latitude = number(body, "latitude");
        Double longitude = number(body, "longitude");
        Double accuracy = number(body, "accuracy");
        if (latitude == null || longitude == null || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Your location is needed to punch in from the office. Allow location for this site and try again.");
        }
        if (accuracy == null || accuracy < 0 || accuracy > MAX_ACCURACY_METRES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Your location is not accurate enough. Turn on Wi-Fi and location services, then try again.");
        }
        OfficeLocation office;
        double distance;
        try {
            office = geofence.getOffice();
            distance = geofence.getDistance(latitude, longitude);
        } catch (IllegalStateException notConfigured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The office location is not set up. Ask HR or Admin.");
        }
        GeofenceDecision.Result result = GeofenceDecision.classify(distance, accuracy, office.getAllowedRadius());
        if (result == GeofenceDecision.Result.RETRY) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "You are near the edge of the office area and your location is not precise enough. Move inside and try again.");
        }
        if (result == GeofenceDecision.Result.WFH) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You are about " + describe(distance) + " from the office. Choose Work From Home, or punch in when you reach the office.");
        }
    }

    private static String describe(double metres) {
        return metres >= 1000 ? String.format(Locale.ROOT, "%.1f km", metres / 1000) : Math.round(metres) + " m";
    }

    private static Double number(Map<String, Object> body, String key) {
        if (body == null) return null;
        Object value = body.get(key);
        try {
            double d = value instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(value).trim());
            return Double.isFinite(d) ? d : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
