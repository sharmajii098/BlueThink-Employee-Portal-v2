package EmployeeManagementSystem.service;

import EmployeeManagementSystem.entity.AiAnswerFeedback;
import EmployeeManagementSystem.entity.AiChatEntry;
import EmployeeManagementSystem.repository.AiAnswerFeedbackRepository;
import EmployeeManagementSystem.repository.RegisterEmployeeRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Thumbs up / down on BlueThink AI answers. People rate only their own saved answers. HR and Admin see
 * counts and the poorly rated answers (question and a short excerpt, without who asked) to improve the AI.
 */
@Service
public class AiFeedbackService {
    static final int MAX_COMMENT = 500, EXCERPT = 1500, KEEP_DAYS = 180;
    private final AiAnswerFeedbackRepository feedback;
    private final AiHistoryService history;
    private final RegisterEmployeeRepository accounts;

    public AiFeedbackService(AiAnswerFeedbackRepository feedback, AiHistoryService history, RegisterEmployeeRepository accounts) {
        this.feedback = feedback; this.history = history; this.accounts = accounts;
    }

    public record Rating(Long entryId, Integer rating, String comment) { }
    public record Saved(Long entryId, int rating) { }
    public record BadAnswer(Long id, Instant at, String question, String answer, String comment) { }
    public record Summary(int days, long helpful, long notHelpful, List<BadAnswer> recentNotHelpful) { }

    @Transactional
    public Saved rate(Rating request) {
        if (request == null || request.entryId() == null || request.rating() == null
                || (request.rating() != 1 && request.rating() != -1))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose helpful or not helpful.");
        String comment = request.comment() == null ? null : request.comment().strip();
        if (comment != null && comment.isEmpty()) comment = null;
        if (comment != null && comment.length() > MAX_COMMENT)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Keep the note under " + MAX_COMMENT + " characters.");
        if (comment != null && !EmployeeManagementSystem.aiservice.AiPrivacyGuard.inspect(comment).isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please remove bank, card or identity numbers from the note.");
        AiChatEntry entry = history.get(request.entryId()); // only the owner's own, still-retained answers
        String owner = history.owner();
        AiAnswerFeedback row = feedback.findByOwnerIdAndEntryId(owner, entry.getId())
                .orElseGet(() -> new AiAnswerFeedback(owner, entry.getId(), entry.getQuestion(), excerpt(entry.getAnswer())));
        row.rate(request.rating(), comment);
        feedback.save(row);
        return new Saved(entry.getId(), request.rating());
    }

    @Transactional(readOnly = true)
    public Summary summary(int days) {
        requireHrOrAdmin();
        int window = Math.max(1, Math.min(days, 90));
        Instant after = Instant.now().minus(Duration.ofDays(window));
        List<BadAnswer> bad = feedback.findByRatingAndCreatedAtAfterOrderByCreatedAtDesc(-1, after, PageRequest.of(0, 50)).stream()
                .map(f -> new BadAnswer(f.getId(), f.getCreatedAt(), f.getQuestion(), f.getAnswerExcerpt(), f.getComment())).toList();
        return new Summary(window, feedback.countByRatingAndCreatedAtAfter(1, after),
                feedback.countByRatingAndCreatedAtAfter(-1, after), bad);
    }

    @Scheduled(cron = "0 40 3 * * *")
    @Transactional
    public void purgeOld() {
        feedback.deleteByCreatedAtBefore(Instant.now().minus(Duration.ofDays(KEEP_DAYS)));
    }

    /** The current database role decides, not only the role inside the sign-in token. */
    private void requireHrOrAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName()))
            throw new AccessDeniedException("Authentication required");
        var account = accounts.findByUserId(auth.getName());
        String role = account == null || account.getRole() == null ? ""
                : account.getRole().toUpperCase(Locale.ROOT).replaceFirst("^ROLE_", "");
        if (!role.equals("HR") && !role.equals("ADMIN")) throw new AccessDeniedException("HR or Admin only");
    }

    static String excerpt(String answer) {
        if (answer == null) return "";
        return answer.length() <= EXCERPT ? answer : answer.substring(0, EXCERPT - 1) + "…";
    }
}
