package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;

public interface FeedLikeRepository extends JpaRepository<FeedLike, Long> {
    boolean existsByPostIdAndUserId(Long postId, String userId);

    @Modifying
    @Query("delete from FeedLike l where l.postId = :postId and l.userId = :userId")
    int deleteLike(@Param("postId") Long postId, @Param("userId") String userId);

    @Modifying
    @Query("delete from FeedLike l where l.postId = :postId")
    int deleteForPost(@Param("postId") Long postId);

    @Query("select l.postId, count(l.id) from FeedLike l where l.postId in :ids group by l.postId")
    List<Object[]> counts(@Param("ids") Collection<Long> ids);

    @Query("select l.postId from FeedLike l where l.postId in :ids and l.userId = :userId")
    List<Long> likedBy(@Param("ids") Collection<Long> ids, @Param("userId") String userId);

    List<FeedLike> findTop3ByPostIdOrderByIdDesc(Long postId);
}
