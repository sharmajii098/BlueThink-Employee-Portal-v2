package EmployeeManagementSystem.service.feed;

import java.time.Instant;
import java.util.List;

/** JSON shapes returned by /api/feed. Field names match the React Company Feed page. */
public final class FeedViews {
    private FeedViews() { }

    public record AuthorView(String username, String name, String designation, String department, String role) { }

    public record MediaView(Long id, String kind, String contentType, Integer durationSeconds, boolean hasPoster) { }

    public record PollOptionView(Long id, String label, long votes) { }

    public record PollView(List<PollOptionView> options, Long myVoteOptionId, long totalVotes, Instant closesAt, boolean closed) { }

    public record CelebrationView(String type, String subjectName, String subjectUsername, Integer years,
                                  String department, String designation) { }

    public record CommentView(Long id, AuthorView author, String body, Instant createdAt, boolean canDelete) { }

    public record PostView(Long id, String kind, AuthorView author, String body, Instant createdAt,
                           List<MediaView> media, PollView poll, CelebrationView celebration,
                           PostView shared, boolean sharedUnavailable,
                           long likeCount, boolean likedByMe, List<String> likers,
                           long commentCount, long shareCount, List<CommentView> comments,
                           boolean canDelete, boolean canModerate, boolean reportedByMe,
                           boolean hidden, String hiddenReason) { }

    public record PageView(List<PostView> items, Long nextBefore) { }

    public record ReportView(Long id, PostView post, String reporterName, String reason, Instant createdAt) { }

    public record ModerationView(List<ReportView> open, List<PostView> hidden) { }

    public record ConfigView(int maxImages, long maxImageBytes, long maxVideoBytes, int maxVideoSeconds,
                             int maxBodyChars, long openReports) { }

    public record UploadView(Long id, String kind, String contentType, Integer durationSeconds, boolean hasPoster) { }
}
