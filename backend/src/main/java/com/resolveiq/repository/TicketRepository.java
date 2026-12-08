package com.resolveiq.repository;

import com.resolveiq.entity.Ticket;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

public interface TicketRepository extends JpaRepository<Ticket, UUID>, JpaSpecificationExecutor<Ticket> {

    @Query(value = "select nextval('ticket_number_seq')", nativeQuery = true)
    long nextTicketNumber();

    /** One joined query for the whole page instead of three lazy loads per row (N+1). */
    @Override
    @EntityGraph(attributePaths = {"requester", "assignee", "department"})
    Page<Ticket> findAll(Specification<Ticket> specification, Pageable pageable);

    @EntityGraph(attributePaths = {"requester", "assignee", "department", "duplicateOf"})
    Optional<Ticket> findWithDetailsById(UUID id);

    @EntityGraph(attributePaths = {"requester", "assignee"})
    List<Ticket> findByIdIn(List<UUID> ids);

    /**
     * Unfinished tickets whose SLA needs attention. SKIP LOCKED (lock timeout -2) lets several
     * application instances run the job at once without handling the same ticket twice.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("""
            select t from Ticket t
            where t.status not in (com.resolveiq.enums.TicketStatus.RESOLVED, com.resolveiq.enums.TicketStatus.CLOSED)
              and ((t.responseBreached = false and t.firstRespondedAt is null and t.responseDueAt <= :now)
                or (t.resolutionBreached = false and t.waitingSince is null and t.resolutionDueAt <= :now))
            order by t.resolutionDueAt
            """)
    List<Ticket> lockNewlyBreached(Instant now, Limit limit);

    @EntityGraph(attributePaths = {"requester", "assignee"})
    @Query("""
            select t from Ticket t
            where t.status not in (com.resolveiq.enums.TicketStatus.RESOLVED, com.resolveiq.enums.TicketStatus.CLOSED)
              and ((t.firstRespondedAt is null and t.responseDueAt > :now)
                or (t.waitingSince is null and t.resolutionDueAt > :now))
            """)
    List<Ticket> findWithRunningSla(Instant now);
}
