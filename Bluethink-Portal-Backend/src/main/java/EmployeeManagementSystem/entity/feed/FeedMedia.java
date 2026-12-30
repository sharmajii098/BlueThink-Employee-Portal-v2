package EmployeeManagementSystem.entity.feed;

import jakarta.persistence.*;
import java.time.Instant;

/** A virus-scanned photo or video. post_id stays empty until the post that uses it is created. */
@Entity
@Table(name = "feed_media",
        uniqueConstraints = @UniqueConstraint(name = "uk_feed_media_storage", columnNames = "storage_name"),
        indexes = {
                @Index(name = "idx_feed_media_post", columnList = "post_id,sort_order"),
                @Index(name = "idx_feed_media_unattached", columnList = "uploaded_by,created_at")
        })
public class FeedMedia {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "post_id") private Long postId;
    @Column(name = "uploaded_by", nullable = false, length = 120) private String uploadedBy;
    @Column(name = "kind", nullable = false, length = 10) private String kind;
    @Column(name = "content_type", nullable = false, length = 60) private String contentType;
    @Column(name = "size_bytes", nullable = false) private long sizeBytes;
    @Column(name = "sha256", nullable = false, length = 64) private String sha256;
    @Column(name = "storage_name", nullable = false, length = 80) private String storageName;
    @Column(name = "poster_storage_name", length = 80) private String posterStorageName;
    @Column(name = "duration_seconds") private Integer durationSeconds;
    @Column(name = "sort_order", nullable = false) private int position;
    @Column(name = "scan_status", nullable = false, length = 20) private String scanStatus;
    @Column(name = "created_at", nullable = false) private Instant createdAt;

    protected FeedMedia() { }

    public FeedMedia(String uploadedBy, String kind, String contentType, long sizeBytes, String sha256,
                     String storageName, String posterStorageName, Integer durationSeconds, String scanStatus) {
        this.uploadedBy = uploadedBy; this.kind = kind; this.contentType = contentType; this.sizeBytes = sizeBytes;
        this.sha256 = sha256; this.storageName = storageName; this.posterStorageName = posterStorageName;
        this.durationSeconds = durationSeconds; this.scanStatus = scanStatus; this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getPostId() { return postId; }
    public void attach(Long postId, int position) { this.postId = postId; this.position = position; }
    public String getUploadedBy() { return uploadedBy; }
    public String getKind() { return kind; }
    public String getContentType() { return contentType; }
    public long getSizeBytes() { return sizeBytes; }
    public String getSha256() { return sha256; }
    public String getStorageName() { return storageName; }
    public String getPosterStorageName() { return posterStorageName; }
    public Integer getDurationSeconds() { return durationSeconds; }
    public int getPosition() { return position; }
    public String getScanStatus() { return scanStatus; }
    public Instant getCreatedAt() { return createdAt; }
}
