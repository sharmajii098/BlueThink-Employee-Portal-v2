package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedMedia;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface FeedMediaRepository extends JpaRepository<FeedMedia, Long> {
    List<FeedMedia> findByPostIdInOrderByPositionAsc(Collection<Long> postIds);
    List<FeedMedia> findByPostId(Long postId);
    List<FeedMedia> findTop200ByPostIdIsNullAndCreatedAtBefore(Instant before);
    long countByUploadedByAndCreatedAtAfter(String uploadedBy, Instant after);
}
