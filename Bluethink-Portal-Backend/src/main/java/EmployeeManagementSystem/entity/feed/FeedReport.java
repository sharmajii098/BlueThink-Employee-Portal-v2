package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

/** An employee's report of a post to HR. The reporter is shown only to HR and Admin. */
@Entity
@Table(name = "feed_reports",
        uniqueConstraints = @UniqueConstraint(name = "uk_feed_report_post_user", columnNames = {"post_id", "reporter_user_id"}),
        indexes = @Index(name = "idx_feed_report_status", columnList = "status,id"))
public class FeedReport {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "post_id", nullable = false) private Long postId;
    @Column(name = "reporter_user_id", nullable = false, length = 120) private String reporterUserId;
    @Column(name = "reason", nullable = false, length = 500) private String reason;
    @Column(name = "status", nullable = false, length = 20) private String status;
    @Column(name = "resolved_by", length = 120) private String resolvedBy;
    @Column(name = "resolution", length = 20) private String resolution;
    @Column(name = "resolved_at") private Instant resolvedAt;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected FeedReport() { }
    public FeedReport(Long postId, String reporterUserId, String reason) {
        this.postId = postId; this.reporterUserId = reporterUserId; this.reason = reason; this.status = "OPEN"; this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getPostId() { return postId; }
    public String getReporterUserId() { return reporterUserId; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public String getResolvedBy() { return resolvedBy; }
    public String getResolution() { return resolution; }
    public Instant getResolvedAt() { return resolvedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void resolve(String by, String resolution) { this.status = "RESOLVED"; this.resolvedBy = by; this.resolution = resolution; this.resolvedAt = Instant.now(); }
}
