package com.resolveiq.repository;

import com.resolveiq.entity.TicketAttachment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketAttachmentRepository extends JpaRepository<TicketAttachment, UUID> {

    @EntityGraph(attributePaths = "uploadedBy")
    List<TicketAttachment> findByTicketIdOrderByCreatedAt(UUID ticketId);

    Optional<TicketAttachment> findByIdAndTicketId(UUID id, UUID ticketId);

    long countByTicketId(UUID ticketId);
}
