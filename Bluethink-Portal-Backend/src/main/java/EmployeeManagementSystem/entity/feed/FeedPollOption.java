package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;

@Entity
@Table(name = "feed_poll_options", indexes = @Index(name = "idx_feed_poll_option_post", columnList = "post_id,sort_order"))
public class FeedPollOption {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "post_id", nullable = false) private Long postId;
    @Column(name = "label", nullable = false, length = 80) private String label;
    @Column(name = "sort_order", nullable = false) private int position;

    protected FeedPollOption() { }
    public FeedPollOption(Long postId, String label, int position) { this.postId = postId; this.label = label; this.position = position; }

    public Long getId() { return id; }
    public Long getPostId() { return postId; }
    public String getLabel() { return label; }
    public int getPosition() { return position; }
}
