package EmployeeManagementSystem.controller;

import EmployeeManagementSystem.service.AiAttachmentService;
import EmployeeManagementSystem.service.AiAuditService;
import EmployeeManagementSystem.service.AiProviderClient;
import EmployeeManagementSystem.service.AiProviderFailure;
import EmployeeManagementSystem.service.AiModelUnavailableException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Files and voice for BlueThink AI: attach a file to ask about it, and turn a short recording into text. */
@RestController
@RequestMapping("/api/ai")
public class AiFilesController {
    static final int MAX_AUDIO_BYTES = 10 * 1024 * 1024, VOICE_PER_10_MIN = 30;
    private final AiAttachmentService attachments;
    private final AiProviderClient provider;
    private final AiAuditService audit;
    private final Map<String, Deque<Instant>> voiceUse = new ConcurrentHashMap<>();

    public AiFilesController(AiAttachmentService attachments, AiProviderClient provider, AiAuditService audit) {
        this.attachments = attachments; this.provider = provider; this.audit = audit;
    }

    @PostMapping(value = "/attachments", consumes = "multipart/form-data")
    public ResponseEntity<AiAttachmentService.View> attach(@RequestPart("file") MultipartFile file) throws IOException {
        if (!provider.agentEnabled())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Questions about files need the smart AI, which is switched off on this server.");
        AiAttachmentService.View view = attachments.attach(file);
        audit.record("ATTACHMENT", "SUCCESS");
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(view);
    }

    @DeleteMapping("/attachments/{id}")
    public ResponseEntity<Void> remove(@PathVariable String id) {
        attachments.remove(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/transcribe", consumes = "multipart/form-data")
    public ResponseEntity<Map<String, String>> transcribe(@RequestPart("audio") MultipartFile audio,
                                                          @RequestParam(required = false) String language) throws IOException {
        if (audio == null || audio.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nothing was recorded. Please try again.");
        if (audio.getSize() > MAX_AUDIO_BYTES) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recordings can be up to 2 minutes.");
        limit(SecurityContextHolder.getContext().getAuthentication() == null ? "?" : SecurityContextHolder.getContext().getAuthentication().getName());
        try {
            String text = provider.transcribe(audio.getBytes(), audio.getOriginalFilename(), audio.getContentType(), language);
            audit.record("VOICE", "SUCCESS");
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("text", text));
        } catch (AiProviderFailure failure) {
            audit.record("VOICE", "PROVIDER_" + failure.kind().name());
            throw new ResponseStatusException(HttpStatus.valueOf(failure.httpStatus()), "Voice could not be turned into text right now. Please type your question.");
        } catch (AiModelUnavailableException off) {
            audit.record("VOICE", "UNAVAILABLE");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Voice input is not switched on for this server. Please type your question.");
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, invalid.getMessage());
        }
    }

    private synchronized void limit(String who) {
        Deque<Instant> times = voiceUse.computeIfAbsent(who, k -> new ArrayDeque<>());
        Instant cutoff = Instant.now().minus(Duration.ofMinutes(10));
        while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) times.pollFirst();
        if (times.size() >= VOICE_PER_10_MIN) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many voice questions in a short time. Please wait a few minutes.");
        times.addLast(Instant.now());
    }
}
