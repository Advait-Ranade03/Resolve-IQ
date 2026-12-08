package com.resolveiq.repository;

import com.resolveiq.entity.RetrievalHistory;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RetrievalHistoryRepository extends JpaRepository<RetrievalHistory, UUID> {

    Page<RetrievalHistory> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
}
