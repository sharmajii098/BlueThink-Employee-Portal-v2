package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedSave;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;

public interface FeedSaveRepository extends JpaRepository<FeedSave, Long> {
    boolean existsByPostIdAndUserId(Long postId, String userId);

    @Modifying
    @Query("delete from FeedSave s where s.postId = :postId and s.userId = :userId")
    int deleteSave(@Param("postId") Long postId, @Param("userId") String userId);

    @Modifying
    @Query("delete from FeedSave s where s.postId = :postId")
    int deleteForPost(@Param("postId") Long postId);

    @Query("select s.postId from FeedSave s where s.postId in :ids and s.userId = :userId")
    List<Long> savedBy(@Param("ids") Collection<Long> ids, @Param("userId") String userId);
}
