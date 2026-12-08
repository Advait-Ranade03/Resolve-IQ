package com.resolveiq.repository;

import com.resolveiq.entity.TicketHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketHistoryRepository extends JpaRepository<TicketHistory, UUID> {

    @EntityGraph(attributePaths = "actor")
    List<TicketHistory> findByTicketIdOrderByCreatedAt(UUID ticketId);
}
