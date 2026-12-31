package EmployeeManagementSystem.repository;

import EmployeeManagementSystem.entity.AiAnswerFeedback;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AiAnswerFeedbackRepository extends JpaRepository<AiAnswerFeedback, Long> {
    Optional<AiAnswerFeedback> findByOwnerIdAndEntryId(String ownerId, Long entryId);
    List<AiAnswerFeedback> findByRatingAndCreatedAtAfterOrderByCreatedAtDesc(Integer rating, Instant after, Pageable page);
    long countByRatingAndCreatedAtAfter(Integer rating, Instant after);
    long deleteByCreatedAtBefore(Instant before);
}
