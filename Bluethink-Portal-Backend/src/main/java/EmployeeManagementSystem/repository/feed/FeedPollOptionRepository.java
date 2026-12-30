package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedPollOption;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;

public interface FeedPollOptionRepository extends JpaRepository<FeedPollOption, Long> {
    List<FeedPollOption> findByPostIdInOrderByPositionAsc(Collection<Long> postIds);
}
