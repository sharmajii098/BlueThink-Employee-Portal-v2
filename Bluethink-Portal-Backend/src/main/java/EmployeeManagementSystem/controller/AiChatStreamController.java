package EmployeeManagementSystem.controller;

import EmployeeManagementSystem.aiservice.AiPrivacyGuard;
import EmployeeManagementSystem.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * BlueThink AI with the answer streamed as it is written (server-sent events), plus answer ratings.
 * Events: status, token, reset, source, action, download, done, error. The request runs on the request
 * thread, so the signed-in account and its permissions apply exactly as for the plain chat endpoint.
 */
@RestController
@RequestMapping("/api/ai")
public class AiChatStreamController {
    private static final Logger log = LoggerFactory.getLogger(AiChatStreamController.class);
    private final AiAssistantService service;
    private final AiHistoryService history;
    private final AiAuditService audit;
    private final AiRequestDiagnostics diagnostics;
    private final AiFeedbackService feedback;
    @Autowired(required = false) private AiAgentService agent;
    @Autowired(required = false) private AiAttachmentService attachments;

    /** The chat request, with the ids of files attached in this chat (optional). */
    public record StreamRequest(String message, String prompt, String contextQuestion, java.util.List<String> attachmentIds,
                                java.util.List<AiAgentService.Turn> history) { }

    public AiChatStreamController(AiAssistantService service, AiHistoryService history, AiAuditService audit,
                                  AiRequestDiagnostics diagnostics, AiFeedbackService feedback) {
        this.service = service; this.history = history; this.audit = audit; this.diagnostics = diagnostics; this.feedback = feedback;
    }

    /** Thrown when the browser has gone away, so no more work is done for it. */
    static final class ClientGone extends RuntimeException {
        ClientGone() { super("Client disconnected", null, false, false); }
    }

    /** Writes events to the open response and keeps the text the person can currently see. */
    static final class Sse implements AiAgentService.Events {
        private final PrintWriter out;
        private final ObjectMapper json = new ObjectMapper();
        private final StringBuilder visible = new StringBuilder();
        private int sources;

        Sse(PrintWriter out) { this.out = out; }

        synchronized void send(String event, Object data) {
            try {
                out.write("event: " + event + "\ndata: " + json.writeValueAsString(data) + "\n\n");
            } catch (IOException e) {
                throw new IllegalStateException("Could not write AI event", e);
            }
            out.flush();
            if (out.checkError()) throw new ClientGone();
        }

        boolean showedText() { return visible.length() > 0; }

        @Override public boolean rich() { return true; }
        @Override public void status(String text) { send("status", Map.of("text", text)); }
        @Override public void token(String text) { visible.append(text); send("token", Map.of("text", text)); }
        @Override public void reset() { visible.setLength(0); send("reset", Map.of()); }
        @Override public void source(String title, String detail) {
            if (++sources <= 8) send("source", Map.of("title", title, "detail", detail == null ? "" : detail));
        }
        @Override public void action(AiActionService.Preview p) {
            Map<String, Object> card = new LinkedHashMap<>();
            card.put("token", p.token()); card.put("type", p.type()); card.put("summary", p.summary());
            card.put("fields", p.fields()); card.put("expiresAt", p.expiresAt().toString());
            send("action", card);
        }
        @Override public void download(Map<String, String> report) { send("download", report); }
    }

    @PostMapping("/chat/stream")
    public void stream(@RequestBody(required = false) StreamRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(200);
        response.setContentType("text/event-stream");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Accel-Buffering", "no");
        Sse sse = new Sse(response.getWriter());
        long started = AiRequestDiagnostics.start();
        AiRequestDiagnostics.Outcome outcome = AiRequestDiagnostics.Outcome.SUCCESS;
        try {
            String message = request == null ? null : (request.message() != null ? request.message() : request.prompt());
            String question = AiChatDataPolicy.requireQuestion(message);
            String previous = AiChatDataPolicy.requireContext(request == null ? null : request.contextQuestion());
            String resolved = AiFollowupResolver.resolve(question, previous);
            java.util.List<AiAttachmentService.Attachment> files = request == null || request.attachmentIds() == null
                    || request.attachmentIds().isEmpty() || attachments == null ? java.util.List.of() : attachments.resolve(request.attachmentIds());
            if (!files.isEmpty() && (agent == null || !agent.enabled()))
                throw new IllegalArgumentException("Questions about attached files need the smart AI, which is switched off on this server.");
            sse.status(files.isEmpty() ? "Thinking…" : "Reading your " + (files.size() == 1 ? "file" : files.size() + " files") + "…");
            java.util.List<AiAgentService.Turn> turns = request == null || request.history() == null ? java.util.List.of()
                    : request.history().stream().limit(40).toList();
            String answer = AiExternalRequestBudget.execute(() -> files.isEmpty() ? answer(question, resolved, sse, turns) : agent.answer(question, sse, files, turns));
            if (!sse.visible.toString().equals(answer)) {
                // The verified router answers in one piece; replace anything shown before it.
                if (sse.showedText()) sse.reset();
                sse.token(answer);
            }
            Long entryId = null;
            try {
                // Private uploaded file excerpts are ephemeral: do not persist them in the chat ledger.
                if (files.isEmpty() && !AiOwnedDocumentSearch.handles(resolved) && !AiKnowledgeService.handles(resolved))
                    entryId = history.saveAndGetId(resolved, answer);
            } catch (DataAccessException ex) {
                log.error("Could not save AI chat history; the answer was still shown", ex);
            }
            audit.record("CHAT", "SUCCESS");
            Map<String, Object> done = new LinkedHashMap<>();
            done.put("aiVersion", AiAssistantService.AI_VERSION);
            if (entryId != null) done.put("entryId", entryId);
            sse.send("done", done);
        } catch (ClientGone gone) {
            audit.record("CHAT", "CLIENT_CLOSED");
        } catch (RuntimeException ex) {
            Problem p = problem(ex);
            outcome = p.outcome();
            audit.record("CHAT", p.auditCode());
            try {
                Map<String, Object> error = new LinkedHashMap<>();
                error.put("status", p.status()); error.put("message", p.message());
                if (p.code() != null) error.put("code", p.code());
                if (p.retryAfter() > 0) error.put("retryAfter", p.retryAfter());
                sse.send("error", error);
            } catch (ClientGone ignored) {
                // Nothing to tell a closed browser.
            }
        } finally {
            diagnostics.record(AiRequestDiagnostics.Operation.CHAT, outcome, started);
        }
    }

    /** Agent first when switched on; the verified keyword router stays as the fallback, as on the plain endpoint. */
    private String answer(String question, String resolved, Sse sse, java.util.List<AiAgentService.Turn> turns) {
        if (agent == null || !agent.enabled()) return service.reply(resolved);
        try {
            return agent.answer(question, sse, java.util.List.of(), turns);
        } catch (AiPrivacyGuard.PrivacyRejectedException | AccessDeniedException | IllegalArgumentException | ClientGone rejected) {
            throw rejected;
        } catch (RuntimeException unavailable) {
            // Once part of an answer is on screen, a silent switch would mix two answers: report the failure instead.
            if (sse.showedText()) throw unavailable;
            log.warn("AI agent unavailable, using the verified router: {}", unavailable.getClass().getSimpleName());
            sse.status("Checking your portal records…");
            return service.reply(resolved);
        }
    }

    record Problem(int status, String message, String code, int retryAfter, String auditCode, AiRequestDiagnostics.Outcome outcome) { }

    /** Same messages as the plain chat endpoint, so both screens explain failures alike. */
    static Problem problem(RuntimeException ex) {
        var E = AiRequestDiagnostics.Outcome.ERROR;
        if (ex instanceof AiPrivacyGuard.PrivacyRejectedException privacy)
            return new Problem(privacy.getStatusCode().value(), "External AI content was rejected by the privacy policy.", null, 0, "PRIVACY_REJECTED", AiRequestDiagnostics.Outcome.INVALID);
        if (ex instanceof IllegalArgumentException)
            return new Problem(400, ex.getMessage(), null, 0, "INVALID_REQUEST", AiRequestDiagnostics.Outcome.INVALID);
        if (ex instanceof AccessDeniedException)
            return new Problem(403, "Access denied or session permissions could not be verified.", null, 0, "DENIED", AiRequestDiagnostics.Outcome.DENIED);
        if (ex instanceof ResponseStatusException status)
            return new Problem(status.getStatusCode().value(), String.valueOf(status.getReason()), null, 0, "ERROR",
                    status.getStatusCode().is4xxClientError() ? AiRequestDiagnostics.Outcome.INVALID : E);
        if (ex instanceof DataAccessException)
            return new Problem(503, "Portal records are temporarily unavailable. Please try again later or contact your administrator.", null, 0, "ERROR", E);
        if (ex instanceof AiModelCircuitOpenException open)
            return new Problem(503, "BlueThink AI model is temporarily recovering. Please retry after the indicated delay.", null, open.retryAfterSeconds(), "MODEL_RECOVERY", E);
        if (ex instanceof AiModelBusyException)
            return new Problem(503, "BlueThink AI is busy answering other questions. Please retry shortly.", null, 5, "CAPACITY_LIMIT", E);
        if (ex instanceof AiExternalRequestBudget.DeadlineExceededException)
            return new Problem(504, "AI request exceeded its processing budget. Please try a shorter question.", null, 0, "REQUEST_DEADLINE", E);
        if (ex instanceof AiProviderFailure failure)
            return new Problem(failure.httpStatus(), failure.getMessage(), "PROVIDER_" + failure.kind().name(),
                    failure.kind() == AiProviderFailure.Kind.RATE_LIMIT ? 10 : 0, "PROVIDER_" + failure.kind().name(), E);
        if (ex instanceof AiModelUnavailableException) {
            log.warn("BlueThink AI model unavailable", ex);
            return new Problem(502, "BlueThink AI model is temporarily unavailable. Try again later or contact your administrator.", null, 0, "ERROR", E);
        }
        log.error("Unexpected BlueThink AI chat failure", ex);
        return new Problem(500, "BlueThink AI could not complete this request. Please try again or contact your administrator.", null, 0, "ERROR", E);
    }

    /** What this server's AI can do, so the chat screen sends requests to the AI instead of its own step-by-step forms. */
    @GetMapping("/capabilities")
    public ResponseEntity<Map<String, Object>> capabilities() {
        boolean on = agent != null && agent.enabled();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("streaming", true, "agent", on, "actions", on));
    }

    @PostMapping("/feedback")
    public ResponseEntity<AiFeedbackService.Saved> rate(@RequestBody(required = false) AiFeedbackService.Rating rating) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(feedback.rate(rating));
    }

    @GetMapping("/feedback/summary")
    public ResponseEntity<AiFeedbackService.Summary> summary(@RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(feedback.summary(days));
    }
}
