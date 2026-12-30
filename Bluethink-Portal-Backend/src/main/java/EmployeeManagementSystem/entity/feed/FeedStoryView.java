package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "feed_story_views",
        uniqueConstraints = @UniqueConstraint(name = "uk_feed_story_view", columnNames = {"story_id", "viewer_user_id"}))
public class FeedStoryView {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "story_id", nullable = false) private Long storyId;
    @Column(name = "viewer_user_id", nullable = false, length = 120) private String viewerUserId;
    @Column(name = "viewed_at", nullable = false) private Instant viewedAt;

    protected FeedStoryView() { }
    public FeedStoryView(Long storyId, String viewerUserId) { this.storyId = storyId; this.viewerUserId = viewerUserId; this.viewedAt = Instant.now(); }

    public Long getId() { return id; }
    public Long getStoryId() { return storyId; }
    public String getViewerUserId() { return viewerUserId; }
    public Instant getViewedAt() { return viewedAt; }
}
