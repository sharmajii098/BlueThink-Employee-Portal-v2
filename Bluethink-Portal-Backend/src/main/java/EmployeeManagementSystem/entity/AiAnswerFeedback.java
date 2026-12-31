package EmployeeManagementSystem.entity;

import jakarta.persistence.*;
import java.time.Instant;

/** One person's thumbs up or down on one saved BlueThink AI answer, with an optional note. */
@Entity
@Table(name = "ai_answer_feedback",
        uniqueConstraints = @UniqueConstraint(name = "uk_ai_feedback_owner_entry", columnNames = {"owner_id", "entry_id"}),
        indexes = @Index(name = "idx_ai_feedback_created", columnList = "created_at"))
public class AiAnswerFeedback {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "owner_id", nullable = false, length = 100) private String ownerId;
    @Column(name = "entry_id", nullable = false) private Long entryId;
    @Column(nullable = false) private Integer rating;
    @Column(name = "note", length = 500) private String comment;
    @Column(nullable = false, length = 2000) private String question;
    @Column(name = "answer_excerpt", nullable = false, length = 1500) private String answerExcerpt;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected AiAnswerFeedback() { }

    public AiAnswerFeedback(String ownerId, Long entryId, String question, String answerExcerpt) {
        this.ownerId = ownerId; this.entryId = entryId; this.question = question; this.answerExcerpt = answerExcerpt;
        this.rating = 1; this.createdAt = Instant.now();
    }

    public void rate(int rating, String comment) {
        this.rating = rating; this.comment = comment; this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getOwnerId() { return ownerId; }
    public Long getEntryId() { return entryId; }
    public Integer getRating() { return rating; }
    public String getComment() { return comment; }
    public String getQuestion() { return question; }
    public String getAnswerExcerpt() { return answerExcerpt; }
    public Instant getCreatedAt() { return createdAt; }
}
