package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedStory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;

public interface FeedStoryRepository extends JpaRepository<FeedStory, Long> {
    @Query("select s from FeedStory s where s.expiresAt > :now order by s.id asc")
    List<FeedStory> active(@Param("now") Instant now, Pageable page);

    boolean existsByMediaIdAndExpiresAtAfter(Long mediaId, Instant now);

    boolean existsByMediaId(Long mediaId);

    long countByAuthorUserIdAndCreatedAtAfter(String authorUserId, Instant after);

    List<FeedStory> findTop200ByExpiresAtBefore(Instant before);
}
