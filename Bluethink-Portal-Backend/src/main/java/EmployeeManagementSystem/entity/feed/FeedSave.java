package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

/** A post someone bookmarked. Only that person sees their saved posts. */
@Entity
@Table(name = "feed_saves",
        uniqueConstraints = @UniqueConstraint(name = "uk_feed_save_post_user", columnNames = {"post_id", "user_id"}),
        indexes = @Index(name = "idx_feed_save_user", columnList = "user_id,id"))
public class FeedSave {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "post_id", nullable = false) private Long postId;
    @Column(name = "user_id", nullable = false, length = 120) private String userId;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected FeedSave() { }
    public FeedSave(Long postId, String userId) { this.postId = postId; this.userId = userId; this.createdAt = Instant.now(); }

    public Long getId() { return id; }
    public Long getPostId() { return postId; }
    public String getUserId() { return userId; }
}
