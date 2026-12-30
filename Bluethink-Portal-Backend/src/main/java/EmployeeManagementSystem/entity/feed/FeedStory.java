package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

/** A photo or video story that everyone can see for 24 hours. */
@Entity
@Table(name = "feed_stories",
        uniqueConstraints = @UniqueConstraint(name = "uk_feed_story_media", columnNames = "media_id"),
        indexes = {
                @Index(name = "idx_feed_story_expires", columnList = "expires_at"),
                @Index(name = "idx_feed_story_author", columnList = "author_user_id,created_at")
        })
public class FeedStory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "author_user_id", nullable = false, length = 120) private String authorUserId;
    @Column(name = "media_id", nullable = false) private Long mediaId;
    @Column(name = "caption", length = 200) private String caption;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "expires_at", nullable = false) private Instant expiresAt;

    protected FeedStory() { }
    public FeedStory(String authorUserId, Long mediaId, String caption, Instant expiresAt) {
        this.authorUserId = authorUserId; this.mediaId = mediaId; this.caption = caption;
        this.createdAt = Instant.now(); this.expiresAt = expiresAt;
    }

    public Long getId() { return id; }
    public String getAuthorUserId() { return authorUserId; }
    public Long getMediaId() { return mediaId; }
    public String getCaption() { return caption; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
}
