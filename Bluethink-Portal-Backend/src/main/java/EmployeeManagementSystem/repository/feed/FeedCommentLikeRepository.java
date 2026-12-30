package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedCommentLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;

public interface FeedCommentLikeRepository extends JpaRepository<FeedCommentLike, Long> {
    boolean existsByCommentIdAndUserId(Long commentId, String userId);

    @Modifying
    @Query("delete from FeedCommentLike l where l.commentId = :commentId and l.userId = :userId")
    int deleteLike(@Param("commentId") Long commentId, @Param("userId") String userId);

    @Query("select l.commentId, count(l.id) from FeedCommentLike l where l.commentId in :ids group by l.commentId")
    List<Object[]> counts(@Param("ids") Collection<Long> ids);

    @Query("select l.commentId from FeedCommentLike l where l.commentId in :ids and l.userId = :userId")
    List<Long> likedBy(@Param("ids") Collection<Long> ids, @Param("userId") String userId);
}
