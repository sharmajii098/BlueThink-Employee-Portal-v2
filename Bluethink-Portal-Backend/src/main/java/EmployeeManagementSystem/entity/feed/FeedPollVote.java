package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

/** One vote per person per poll; the unique key stops double votes even under parallel requests. */
@Entity
@Table(name = "feed_poll_votes",
        uniqueConstraints = @UniqueConstraint(name = "uk_feed_vote_post_user", columnNames = {"post_id", "user_id"}),
        indexes = @Index(name = "idx_feed_vote_option", columnList = "option_id"))
public class FeedPollVote {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "post_id", nullable = false) private Long postId;
    @Column(name = "option_id", nullable = false) private Long optionId;
    @Column(name = "user_id", nullable = false, length = 120) private String userId;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected FeedPollVote() { }
    public FeedPollVote(Long postId, Long optionId, String userId) {
        this.postId = postId; this.optionId = optionId; this.userId = userId; this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getPostId() { return postId; }
    public Long getOptionId() { return optionId; }
    public String getUserId() { return userId; }
    public Instant getCreatedAt() { return createdAt; }
}
