package EmployeeManagementSystem.faceattendance;

import EmployeeManagementSystem.repository.EmployeeRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Self-service only: the employee always comes from the signed-in session, never from the request. */
@RestController
@RequestMapping("/api/face-attendance")
public class FaceRegistrationController {
    private static final long MAX_IMAGE_BYTES = 3L * 1024 * 1024;

    private final ObjectProvider<FaceRegistrationService> registration;
    private final EmployeeRepository employees;

    /** Webcam-tested starting point; OpenCV's 0.363 demo value lets similar-looking people through. */
    private final double matchThreshold;

    public FaceRegistrationController(ObjectProvider<FaceRegistrationService> registration, EmployeeRepository employees,
                                      @Value("${bluethink.face-attendance.match-threshold:0.50}") double matchThreshold) {
        this.registration = registration;
        this.employees = employees;
        this.matchThreshold = matchThreshold;
    }

    @GetMapping("/status")
    public Map<String, Object> status(Authentication auth) {
        FaceRegistrationService service = registration.getIfAvailable();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("available", service != null);
        out.put("registered", service != null && service.isRegistered(employeeId(auth)));
        out.put("policyVersion", FaceRegistrationService.POLICY_VERSION);
        return out;
    }

    @PostMapping("/registration")
    public Map<String, Object> register(Authentication auth, @RequestParam("photos") List<MultipartFile> photos,
                                        @RequestParam("agreed") boolean agreed,
                                        @RequestParam("policyVersion") String policyVersion) {
        FaceRegistrationService service = required();
        if (photos.size() != FaceRegistrationService.FRAMES) {
            throw new IllegalArgumentException("Exactly " + FaceRegistrationService.FRAMES + " photos are required.");
        }
        long employeeId = employeeId(auth);
        if (service.isRegistered(employeeId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Your face is already registered. Delete it before registering again.");
        }
        List<byte[]> frames = new ArrayList<>();
        try {
            for (MultipartFile photo : photos) frames.add(read(photo));
            service.register(employeeId, agreed, policyVersion, frames);
        } finally {
            for (byte[] frame : frames) Arrays.fill(frame, (byte) 0);
        }
        return Map.of("registered", true);
    }

    @PostMapping("/test")
    public Map<String, Object> test(Authentication auth, @RequestParam("photo") List<MultipartFile> photos) {
        FaceRegistrationService service = required();
        long employeeId = employeeId(auth);
        if (!service.isRegistered(employeeId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Register your face first.");
        }
        List<byte[]> frames = new ArrayList<>();
        try {
            for (MultipartFile photo : photos) frames.add(read(photo));
            FaceRegistrationService.MatchScore result = service.scoreMatch(employeeId, frames, matchThreshold);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("matched", result.matched());
            out.put("score", result.lowestScore());
            out.put("threshold", result.threshold());
            out.put("photos", frames.size());
            return out;
        } finally {
            for (byte[] frame : frames) Arrays.fill(frame, (byte) 0);
        }
    }
    @DeleteMapping("/registration")
    public Map<String, Object> delete(Authentication auth) {
        required().delete(employeeId(auth));
        return Map.of("registered", false);
    }

    private FaceRegistrationService required() {
        FaceRegistrationService service = registration.getIfAvailable();
        if (service == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Face registration is not switched on.");
        }
        return service;
    }

    private long employeeId(Authentication auth) {
        if (auth == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        return employees.findByRegisterEmployee_UserId(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee record not found."))
                .getId();
    }

    private static byte[] read(MultipartFile photo) {
        if (photo == null || photo.isEmpty() || photo.getSize() > MAX_IMAGE_BYTES) {
            throw new IllegalArgumentException("Each photo must be an image under 3 MB.");
        }
        try {
            return photo.getBytes();
        } catch (IOException error) {
            throw new IllegalArgumentException("A photo could not be read. Please try again.");
        }
    }
}
