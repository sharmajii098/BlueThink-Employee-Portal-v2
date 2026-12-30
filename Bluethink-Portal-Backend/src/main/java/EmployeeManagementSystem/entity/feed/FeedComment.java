package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "feed_comments", indexes = {
        @Index(name = "idx_feed_comment_post", columnList = "post_id,id"),
        @Index(name = "idx_feed_comment_author", columnList = "author_user_id,created_at")
})
public class FeedComment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "post_id", nullable = false) private Long postId;
    @Column(name = "author_user_id", nullable = false, length = 120) private String authorUserId;
    @Column(name = "body", nullable = false, length = 1000) private String body;
    @Column(name = "deleted", nullable = false) private boolean deleted;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected FeedComment() { }
    public FeedComment(Long postId, String authorUserId, String body) {
        this.postId = postId; this.authorUserId = authorUserId; this.body = body; this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getPostId() { return postId; }
    public String getAuthorUserId() { return authorUserId; }
    public String getBody() { return body; }
    public boolean isDeleted() { return deleted; }
    public void markDeleted() { this.deleted = true; }
    public Instant getCreatedAt() { return createdAt; }
}
