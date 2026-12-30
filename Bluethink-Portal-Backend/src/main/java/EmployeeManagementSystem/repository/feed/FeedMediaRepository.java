package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedMedia;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface FeedMediaRepository extends JpaRepository<FeedMedia, Long> {
    List<FeedMedia> findByPostIdInOrderByPositionAsc(Collection<Long> postIds);
    List<FeedMedia> findByPostId(Long postId);
    @org.springframework.data.jpa.repository.Query("select m from FeedMedia m where m.postId is null and m.createdAt < :before and not exists (select s.id from FeedStory s where s.mediaId = m.id and s.expiresAt > :now)")
    List<FeedMedia> unusedBefore(@org.springframework.data.repository.query.Param("before") Instant before, @org.springframework.data.repository.query.Param("now") Instant now, org.springframework.data.domain.Pageable page);
    long countByUploadedByAndCreatedAtAfter(String uploadedBy, Instant after);
}
