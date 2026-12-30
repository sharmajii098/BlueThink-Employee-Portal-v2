package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedComment;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface FeedCommentRepository extends JpaRepository<FeedComment, Long> {
    @Query("select c.postId, count(c.id) from FeedComment c where c.postId in :ids and c.deleted = false group by c.postId")
    List<Object[]> counts(@Param("ids") Collection<Long> ids);

    List<FeedComment> findTop2ByPostIdAndParentIdIsNullAndDeletedFalseOrderByIdDesc(Long postId);

    @Query("select c.parentId, count(c.id) from FeedComment c where c.parentId in :ids and c.deleted = false group by c.parentId")
    List<Object[]> replyCounts(@Param("ids") Collection<Long> ids);

    List<FeedComment> findByPostIdAndDeletedFalseOrderByIdAsc(Long postId, Pageable page);

    List<FeedComment> findByParentIdAndDeletedFalse(Long parentId);

    long countByAuthorUserIdAndCreatedAtAfter(String authorUserId, Instant after);
}
