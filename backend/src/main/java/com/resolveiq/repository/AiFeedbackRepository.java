package com.resolveiq.repository;

import com.resolveiq.entity.AiFeedback;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiFeedbackRepository extends JpaRepository<AiFeedback, UUID> {

    @EntityGraph(attributePaths = "user")
    List<AiFeedback> findByRecommendationIdInOrderByCreatedAt(Collection<UUID> recommendationIds);
}
