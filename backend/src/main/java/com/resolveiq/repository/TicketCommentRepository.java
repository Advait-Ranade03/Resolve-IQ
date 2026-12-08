package com.resolveiq.repository;

import com.resolveiq.entity.TicketComment;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TicketCommentRepository extends JpaRepository<TicketComment, UUID> {

    @EntityGraph(attributePaths = {"author", "author.roles"})
    @Query("""
            select c from TicketComment c
            where c.ticket.id = :ticketId and (:includeInternal = true or c.internal = false)
            order by c.createdAt
            """)
    List<TicketComment> findForTicket(UUID ticketId, boolean includeInternal);
}
