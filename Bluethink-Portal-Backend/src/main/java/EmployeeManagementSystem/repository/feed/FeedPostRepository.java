package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedPost;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface FeedPostRepository extends JpaRepository<FeedPost, Long> {
    @Query("select p from FeedPost p where p.deletedAt is null and p.hidden = false and p.id < :before order by p.id desc")
    List<FeedPost> visibleBefore(@Param("before") Long before, Pageable page);

    @Query("select p from FeedPost p where p.deletedAt is null and p.hidden = false and p.kind = :kind and p.id < :before order by p.id desc")
    List<FeedPost> visibleKindBefore(@Param("kind") String kind, @Param("before") Long before, Pageable page);

    @Query("select p from FeedPost p where p.deletedAt is null and p.hidden = false and p.id < :before and exists (select m.id from FeedMedia m where m.postId = p.id) order by p.id desc")
    List<FeedPost> visibleWithMediaBefore(@Param("before") Long before, Pageable page);

    @Query("select p from FeedPost p where p.deletedAt is null and p.hidden = true order by p.hiddenAt desc")
    List<FeedPost> hiddenPosts(Pageable page);

    @Query("select l.postId, count(l.id) from FeedLike l, FeedPost p where l.postId = p.id and p.deletedAt is null and p.hidden = false and p.createdAt > :since group by l.postId order by count(l.id) desc, l.postId desc")
    List<Object[]> mostLikedSince(@Param("since") Instant since, Pageable page);

    @Query("select p.sharedPostId, count(p.id) from FeedPost p where p.sharedPostId in :ids and p.deletedAt is null and p.hidden = false group by p.sharedPostId")
    List<Object[]> shareCounts(@Param("ids") Collection<Long> ids);

    long countByAuthorUserIdAndCreatedAtAfter(String authorUserId, Instant after);

    boolean existsByCelebrationKey(String celebrationKey);
}
