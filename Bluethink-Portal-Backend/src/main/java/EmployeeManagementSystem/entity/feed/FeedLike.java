package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "feed_likes",
        uniqueConstraints = @UniqueConstraint(name = "uk_feed_like_post_user", columnNames = {"post_id", "user_id"}),
        indexes = @Index(name = "idx_feed_like_user", columnList = "user_id"))
public class FeedLike {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "post_id", nullable = false) private Long postId;
    @Column(name = "user_id", nullable = false, length = 120) private String userId;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected FeedLike() { }
    public FeedLike(Long postId, String userId) { this.postId = postId; this.userId = userId; this.createdAt = Instant.now(); }

    public Long getId() { return id; }
    public Long getPostId() { return postId; }
    public String getUserId() { return userId; }
    public Instant getCreatedAt() { return createdAt; }
}
