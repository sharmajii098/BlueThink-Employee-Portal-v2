package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedPollVote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;

public interface FeedPollVoteRepository extends JpaRepository<FeedPollVote, Long> {
    @Query("select v.optionId, count(v.id) from FeedPollVote v where v.postId in :ids group by v.optionId")
    List<Object[]> counts(@Param("ids") Collection<Long> ids);

    List<FeedPollVote> findByPostIdInAndUserId(Collection<Long> postIds, String userId);

    boolean existsByPostIdAndUserId(Long postId, String userId);
}
