package com.resolveiq.repository;

import com.resolveiq.entity.AiRecommendation;
import com.resolveiq.enums.RecommendationStatus;
import com.resolveiq.enums.RecommendationType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AiRecommendationRepository extends JpaRepository<AiRecommendation, UUID> {

    @EntityGraph(attributePaths = {"ticket", "ticket.assignee", "ticket.requester"})
    Optional<AiRecommendation> findWithTicketById(UUID id);

    List<AiRecommendation> findByTicketIdOrderByCreatedAtDesc(UUID ticketId);

    @EntityGraph(attributePaths = {"ticket", "ticket.assignee", "ticket.requester"})
    Page<AiRecommendation> findByTypeOrderByCreatedAtDesc(RecommendationType type, Pageable pageable);

    boolean existsByTicketIdAndTypeAndStatusIn(UUID ticketId, RecommendationType type, List<RecommendationStatus> statuses);

    @Modifying
    @Query("""
            update AiRecommendation r set r.status = com.resolveiq.enums.RecommendationStatus.PROCESSING, r.updatedAt = :now
            where r.id = :id and r.status = com.resolveiq.enums.RecommendationStatus.PENDING
            """)
    int claim(UUID id, Instant now);

    /** Returns work to the queue that a crashed or restarted instance never finished. */
    @Modifying
    @Query("""
            update AiRecommendation r set r.status = com.resolveiq.enums.RecommendationStatus.PENDING
            where r.status = com.resolveiq.enums.RecommendationStatus.PROCESSING and r.updatedAt < :cutoff
            """)
    int releaseStale(Instant cutoff);

    @Query("""
            select r.id from AiRecommendation r
            where r.status = com.resolveiq.enums.RecommendationStatus.PENDING and r.createdAt < :cutoff
            order by r.createdAt
            """)
    List<UUID> findWaiting(Instant cutoff, Pageable pageable);
}
