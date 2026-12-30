package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedStoryView;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;

public interface FeedStoryViewRepository extends JpaRepository<FeedStoryView, Long> {
    boolean existsByStoryIdAndViewerUserId(Long storyId, String viewerUserId);

    @Query("select v.storyId from FeedStoryView v where v.storyId in :ids and v.viewerUserId = :userId")
    List<Long> seenBy(@Param("ids") Collection<Long> ids, @Param("userId") String userId);

    @Query("select v.storyId, count(v.id) from FeedStoryView v where v.storyId in :ids group by v.storyId")
    List<Object[]> counts(@Param("ids") Collection<Long> ids);

    List<FeedStoryView> findByStoryIdOrderByViewedAtDesc(Long storyId);

    @Modifying
    @Query("delete from FeedStoryView v where v.storyId = :storyId")
    int deleteForStory(@Param("storyId") Long storyId);
}
