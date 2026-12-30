package EmployeeManagementSystem.repository.feed;

import EmployeeManagementSystem.entity.feed.FeedReport;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;

public interface FeedReportRepository extends JpaRepository<FeedReport, Long> {
    List<FeedReport> findByStatusOrderByIdDesc(String status, Pageable page);
    List<FeedReport> findByPostIdAndStatus(Long postId, String status);
    List<FeedReport> findByPostIdInAndReporterUserId(Collection<Long> postIds, String reporterUserId);
    boolean existsByPostIdAndReporterUserId(Long postId, String reporterUserId);
    long countByStatus(String status);
}
