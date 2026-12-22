package EmployeeManagementSystem.faceattendance;

import EmployeeManagementSystem.controller.FrontendApiController;
import EmployeeManagementSystem.repository.EmployeeRepository;
import EmployeeManagementSystem.service.PunchLocationPolicy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Punch with face. The employee always comes from the signed-in session, never from the request. */
@RestController
@RequestMapping("/api/face-attendance")
public class FacePunchController {
    private static final long MAX_IMAGE_BYTES = 3L * 1024 * 1024;

    private final ObjectProvider<FacePunchService> punches;
    private final FaceAttendanceGuard guard;
    private final ObjectProvider<FrontendApiController> portal;
    private final EmployeeRepository employees;
    private final PunchLocationPolicy location;

    public FacePunchController(ObjectProvider<FacePunchService> punches, FaceAttendanceGuard guard,
                               ObjectProvider<FrontendApiController> portal, EmployeeRepository employees,
                               PunchLocationPolicy location) {
        this.punches = punches;
        this.guard = guard;
        this.portal = portal;
        this.employees = employees;
        this.location = location;
    }

    @GetMapping("/punch-status")
    public Map<String, Object> punchStatus(Authentication auth) {
        long employeeId = employeeId(auth);
        FacePunchService service = punches.getIfAvailable();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", guard.isEnabled());
        out.put("available", service != null);
        out.put("registered", service != null && service.isRegistered(employeeId));
        out.put("approved", service != null && service.isApproved(employeeId));
        out.put("required", guard.faceRequiredFor(employeeId));
        out.put("locationCheck", location.isEnabled());
        out.put("antiSpoof", service == null ? "OFF" : service.antiSpoofAvailable() ? service.settings().padMode().name() : "NOT_INSTALLED");
        return out;
    }

    @PostMapping("/punch-challenge")
    public Map<String, Object> challenge(Authentication auth, @RequestBody Map<String, Object> body) {
        FacePunchService service = required();
        long employeeId = employeeId(auth);
        if (!service.isRegistered(employeeId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Register your face first.");
        FacePunchService.Challenge c = service.issue(employeeId, action(body == null ? null : body.get("action")));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("token", c.token());
        out.put("action", c.action().name());
        out.put("turn", c.turn().name());
        out.put("expiresAt", c.expiresAt().toString());
        return out;
    }

    @PostMapping("/punch")
    public ResponseEntity<Map<String, Object>> punch(Authentication auth, @RequestParam("action") String action,
                                                     @RequestParam("token") String token,
                                                     @RequestParam(value = "workMode", required = false) String workMode,
                                                     @RequestParam(value = "latitude", required = false) Double latitude,
                                                     @RequestParam(value = "longitude", required = false) Double longitude,
                                                     @RequestParam(value = "accuracy", required = false) Double accuracy,
                                                     @RequestParam("photo") List<MultipartFile> photos) {
        FacePunchService service = required();
        long employeeId = employeeId(auth);
        FacePunchAction punchAction = action(action);
        Map<String, Object> punchBody = workModeBody(workMode);
        if (latitude != null) punchBody.put("latitude", latitude);
        if (longitude != null) punchBody.put("longitude", longitude);
        if (accuracy != null) punchBody.put("accuracy", accuracy);
        // Check the location before the face, so a wrong place does not use up the face check.
        if (punchAction == FacePunchAction.PUNCH_IN) location.requireOfficeLocation(punchBody);
        List<byte[]> frames = read(photos);
        FaceLivenessRules.Decision decision;
        try {
            decision = service.verify(employeeId, punchAction, token, frames);
        } finally {
            wipe(frames);
        }
        Map<String, Object> out = decisionMap(decision);
        if (!decision.passed()) return ResponseEntity.status(HttpStatus.FORBIDDEN).body(out);
        FrontendApiController attendance = portal.getObject();
        Map<String, Object> record = guard.runVerified(() -> punchAction == FacePunchAction.PUNCH_IN
                ? attendance.punchIn(auth, punchBody)
                : attendance.punchOut(auth));
        out.put("attendance", record);
        return ResponseEntity.ok(out);
    }

    /** Same checks as a punch, but nothing is recorded. Shows the scores so the settings can be tuned. */
    @PostMapping("/practice")
    public Map<String, Object> practice(Authentication auth, @RequestParam("turn") String turn,
                                        @RequestParam("photo") List<MultipartFile> photos) {
        FacePunchService service = required();
        long employeeId = employeeId(auth);
        if (!service.isRegistered(employeeId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Register your face first.");
        FaceLivenessRules.Turn direction;
        try { direction = FaceLivenessRules.Turn.parse(turn); }
        catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Turn must be LEFT or RIGHT."); }
        List<byte[]> frames = read(photos);
        try {
            return decisionMap(service.practice(employeeId, direction, frames));
        } finally {
            wipe(frames);
        }
    }

    private static Map<String, Object> decisionMap(FaceLivenessRules.Decision d) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("passed", d.passed());
        out.put("reason", d.reason());
        out.put("message", d.message());
        out.put("turn", d.turn().name());
        out.put("photos", d.frames());
        out.put("match", round(d.bestCentreMatch()));
        out.put("lowestMatch", round(d.lowestMatch()));
        out.put("turnSeen", round(d.bestTurn()));
        out.put("antiSpoof", round(d.padScore()));
        return out;
    }

    private static Double round(double value) {
        return Double.isFinite(value) ? Math.round(value * 100) / 100.0 : null;
    }

    private static Map<String, Object> workModeBody(String workMode) {
        Map<String, Object> body = new HashMap<>();
        if (workMode != null && !workMode.isBlank()) body.put("workMode", workMode);
        return body;
    }

    private static FacePunchAction action(Object value) {
        try {
            return FacePunchAction.valueOf(String.valueOf(value).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Action must be PUNCH_IN or PUNCH_OUT.");
        }
    }

    private FacePunchService required() {
        FacePunchService service = punches.getIfAvailable();
        if (service == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Punch with face is not switched on.");
        return service;
    }

    private long employeeId(Authentication auth) {
        if (auth == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        return employees.findByRegisterEmployee_UserId(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee record not found."))
                .getId();
    }

    private static List<byte[]> read(List<MultipartFile> photos) {
        if (photos == null || photos.size() < FaceLivenessRules.MIN_FRAMES || photos.size() > FaceLivenessRules.MAX_FRAMES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Send " + FaceLivenessRules.MIN_FRAMES + " to " + FaceLivenessRules.MAX_FRAMES + " photos.");
        }
        List<byte[]> frames = new ArrayList<>();
        for (MultipartFile photo : photos) {
            if (photo == null || photo.isEmpty() || photo.getSize() > MAX_IMAGE_BYTES) {
                wipe(frames);
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each photo must be an image under 3 MB.");
            }
            try {
                frames.add(photo.getBytes());
            } catch (IOException e) {
                wipe(frames);
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A photo could not be read. Please try again.");
            }
        }
        return frames;
    }

    private static void wipe(List<byte[]> frames) {
        for (byte[] frame : frames) Arrays.fill(frame, (byte) 0);
    }
}
