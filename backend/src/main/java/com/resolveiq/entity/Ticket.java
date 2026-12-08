package com.resolveiq.entity;

import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.enums.TicketStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Formula;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "tickets")
public class Ticket extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private Long ticketNumber;

    private String title;

    @Column(columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private TicketStatus status = TicketStatus.OPEN;

    @Enumerated(EnumType.STRING)
    private TicketPriority priority;

    /** Sorting by the enum's text would put CRITICAL before HIGH before LOW before MEDIUM. */
    @Formula("(case priority when 'CRITICAL' then 4 when 'HIGH' then 3 when 'MEDIUM' then 2 else 1 end)")
    private Integer priorityRank;

    @Enumerated(EnumType.STRING)
    private TicketCategory category;

    @Enumerated(EnumType.STRING)
    private SupportTeam supportTeam;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_id")
    private User requester;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignee_id")
    private User assignee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "duplicate_of_id")
    private Ticket duplicateOf;

    @Column(columnDefinition = "text")
    private String resolutionNotes;

    private Instant responseDueAt;
    private Instant resolutionDueAt;
    /** Start of the resolution clock: creation time, or the last time the ticket was reopened. */
    private Instant slaStartedAt;
    private Instant firstRespondedAt;
    private Instant resolvedAt;
    private Instant closedAt;
    /** Set while WAITING_FOR_USER; the resolution clock is paused from this moment. */
    private Instant waitingSince;
    private long pausedSeconds;
    private boolean responseBreached;
    private boolean resolutionBreached;
    private int escalationLevel;
    private Instant escalatedAt;

    /** Optimistic lock: two engineers editing the same ticket cannot silently overwrite each other. */
    @Version
    private long version;

    public String reference() {
        return "INC-" + ticketNumber;
    }

    public boolean isRequestedBy(UUID userId) {
        return requester.getId().equals(userId);
    }

    public boolean isAssignedTo(UUID userId) {
        return assignee != null && assignee.getId().equals(userId);
    }
}
