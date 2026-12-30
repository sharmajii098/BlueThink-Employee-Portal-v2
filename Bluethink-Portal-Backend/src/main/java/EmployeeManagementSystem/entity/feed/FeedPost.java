package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

/** One Company Feed post. Deleted posts keep their row so shares can say the original is gone. */
@Entity
@Table(name = "feed_posts",
        uniqueConstraints = @UniqueConstraint(name = "uk_feed_post_celebration", columnNames = "celebration_key"),
        indexes = {
                @Index(name = "idx_feed_post_visible", columnList = "deleted_at,hidden,id"),
                @Index(name = "idx_feed_post_author", columnList = "author_user_id,created_at"),
                @Index(name = "idx_feed_post_shared", columnList = "shared_post_id")
        })
public class FeedPost {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "author_user_id", length = 120) private String authorUserId;
    @Column(name = "kind", nullable = false, length = 20) private String kind;
    @Column(name = "body", nullable = false, length = 4000) private String body;
    @Column(name = "shared_post_id") private Long sharedPostId;
    @Column(name = "poll_closes_at") private Instant pollClosesAt;
    @Column(name = "celebration_type", length = 30) private String celebrationType;
    @Column(name = "celebration_user_id", length = 120) private String celebrationUserId;
    @Column(name = "celebration_name", length = 160) private String celebrationName;
    @Column(name = "celebration_detail", length = 240) private String celebrationDetail;
    @Column(name = "celebration_years") private Integer celebrationYears;
    @Column(name = "celebration_key", length = 160) private String celebrationKey;
    @Column(name = "hidden", nullable = false) private boolean hidden;
    @Column(name = "hidden_by", length = 120) private String hiddenBy;
    @Column(name = "hidden_reason", length = 300) private String hiddenReason;
    @Column(name = "hidden_at") private Instant hiddenAt;
    @Column(name = "deleted_at") private Instant deletedAt;
    @Column(name = "deleted_by", length = 120) private String deletedBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected FeedPost() { }

    public FeedPost(String authorUserId, String kind, String body) {
        this.authorUserId = authorUserId;
        this.kind = kind;
        this.body = body == null ? "" : body;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getAuthorUserId() { return authorUserId; }
    public String getKind() { return kind; }
    public String getBody() { return body; }
    public Long getSharedPostId() { return sharedPostId; }
    public void setSharedPostId(Long sharedPostId) { this.sharedPostId = sharedPostId; }
    public Instant getPollClosesAt() { return pollClosesAt; }
    public void setPollClosesAt(Instant pollClosesAt) { this.pollClosesAt = pollClosesAt; }
    public String getCelebrationType() { return celebrationType; }
    public String getCelebrationUserId() { return celebrationUserId; }
    public String getCelebrationName() { return celebrationName; }
    public String getCelebrationDetail() { return celebrationDetail; }
    public Integer getCelebrationYears() { return celebrationYears; }
    public String getCelebrationKey() { return celebrationKey; }
    public void setCelebration(String type, String userId, String name, String detail, Integer years, String key) {
        this.celebrationType = type; this.celebrationUserId = userId; this.celebrationName = name;
        this.celebrationDetail = detail; this.celebrationYears = years; this.celebrationKey = key;
    }
    public boolean isHidden() { return hidden; }
    public String getHiddenBy() { return hiddenBy; }
    public String getHiddenReason() { return hiddenReason; }
    public Instant getHiddenAt() { return hiddenAt; }
    public void hide(String by, String reason) { this.hidden = true; this.hiddenBy = by; this.hiddenReason = reason; this.hiddenAt = Instant.now(); }
    public void unhide() { this.hidden = false; this.hiddenBy = null; this.hiddenReason = null; this.hiddenAt = null; }
    public Instant getDeletedAt() { return deletedAt; }
    public String getDeletedBy() { return deletedBy; }
    public void markDeleted(String by) { this.deletedAt = Instant.now(); this.deletedBy = by; }
    public Instant getCreatedAt() { return createdAt; }
}
