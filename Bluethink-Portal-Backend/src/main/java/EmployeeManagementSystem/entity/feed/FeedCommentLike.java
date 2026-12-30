package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "feed_comment_likes",
        uniqueConstraints = @UniqueConstraint(name = "uk_feed_comment_like", columnNames = {"comment_id", "user_id"}))
public class FeedCommentLike {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "comment_id", nullable = false) private Long commentId;
    @Column(name = "user_id", nullable = false, length = 120) private String userId;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected FeedCommentLike() { }
    public FeedCommentLike(Long commentId, String userId) { this.commentId = commentId; this.userId = userId; this.createdAt = Instant.now(); }

    public Long getId() { return id; }
    public Long getCommentId() { return commentId; }
    public String getUserId() { return userId; }
}
