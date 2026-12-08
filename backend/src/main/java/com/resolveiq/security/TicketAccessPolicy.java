package com.resolveiq.security;

import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.exception.ResourceNotFoundException;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Every ticket permission rule in one place.
 * <ul>
 *   <li>Employees see only tickets they raised.</li>
 *   <li>Engineers can read every ticket (needed for triage and duplicate checks) but change only
 *       tickets assigned to them, or unassigned ones they are triaging.</li>
 *   <li>Administrators can do everything.</li>
 * </ul>
 */
@Component
public class TicketAccessPolicy {

    private static final Set<TicketStatus> EDITABLE_BY_REQUESTER =
            EnumSet.of(TicketStatus.OPEN, TicketStatus.TRIAGED);

    public boolean canView(AuthenticatedUser user, Ticket ticket) {
        return user.isStaff() || ticket.isRequestedBy(user.id());
    }

    public boolean canWork(AuthenticatedUser user, Ticket ticket) {
        return user.isAdmin() || (user.isStaff() && ticket.isAssignedTo(user.id()));
    }

    public boolean canTriage(AuthenticatedUser user, Ticket ticket) {
        return canWork(user, ticket) || (user.isStaff() && ticket.getAssignee() == null);
    }

    public boolean canEdit(AuthenticatedUser user, Ticket ticket) {
        if (ticket.getStatus().isFinished()) {
            return false;
        }
        return canWork(user, ticket)
                || (ticket.isRequestedBy(user.id()) && EDITABLE_BY_REQUESTER.contains(ticket.getStatus()));
    }

    /** The requester may only reopen; resolving and closing stay with support staff. */
    public boolean canTransition(AuthenticatedUser user, Ticket ticket, TicketStatus target) {
        if (!ticket.getStatus().canTransitionTo(target)) {
            return false;
        }
        return switch (target) {
            case REOPENED -> canWork(user, ticket) || ticket.isRequestedBy(user.id());
            case TRIAGED -> canTriage(user, ticket);
            // Reached by assigning someone, never by setting the status directly.
            case ASSIGNED -> false;
            default -> canWork(user, ticket);
        };
    }

    /** Answers "not found" rather than "forbidden" so ticket ids cannot be probed. */
    public void requireView(AuthenticatedUser user, Ticket ticket) {
        if (!canView(user, ticket)) {
            throw ResourceNotFoundException.of("Ticket", ticket.getId());
        }
    }

    public void requireWork(AuthenticatedUser user, Ticket ticket) {
        requireView(user, ticket);
        if (!canWork(user, ticket)) {
            throw new AccessDeniedException("Only the assigned engineer or an administrator can do this");
        }
    }

    public void requireTriage(AuthenticatedUser user, Ticket ticket) {
        requireView(user, ticket);
        if (!canTriage(user, ticket)) {
            throw new AccessDeniedException("This ticket is assigned to another engineer");
        }
    }
}
