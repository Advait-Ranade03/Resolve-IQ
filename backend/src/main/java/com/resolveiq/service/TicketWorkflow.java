package com.resolveiq.service;

import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.HistoryAction;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.service.event.TicketEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * The only place that changes a ticket's status. Every side effect of a transition - SLA clocks,
 * timestamps, history, events - is applied here and so cannot be forgotten by a caller.
 * Permission checks are the caller's job.
 */
@Component
@RequiredArgsConstructor
public class TicketWorkflow {

    private final SlaService sla;
    private final TicketHistoryRecorder history;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public void transition(Ticket ticket, TicketStatus target, AuthenticatedUser actor) {
        TicketStatus from = ticket.getStatus();
        if (!from.canTransitionTo(target)) {
            throw new BusinessRuleException("A ticket cannot move from %s to %s. Allowed: %s"
                    .formatted(from, target, from.allowedTransitions()));
        }
        Instant now = clock.instant();

        if (from == TicketStatus.WAITING_FOR_USER) {
            sla.resume(ticket, now);
        }
        switch (target) {
            case ASSIGNED, IN_PROGRESS -> {
                if (ticket.getAssignee() == null) {
                    throw new BusinessRuleException("Assign the ticket to an engineer first");
                }
                if (target == TicketStatus.IN_PROGRESS) {
                    markFirstResponse(ticket, now);
                }
            }
            case WAITING_FOR_USER -> sla.pause(ticket, now);
            case RESOLVED -> {
                if (ticket.getResolutionNotes() == null || ticket.getResolutionNotes().isBlank()) {
                    throw new BusinessRuleException("Resolution notes are required to resolve a ticket");
                }
                // The scheduler may not have run since the deadline passed, so settle the outcome now.
                if (SlaCalculator.isResolutionOverdue(ticket, now)) {
                    ticket.setResolutionBreached(true);
                }
                ticket.setResolvedAt(now);
            }
            case CLOSED -> ticket.setClosedAt(now);
            case REOPENED -> {
                ticket.setResolvedAt(null);
                ticket.setClosedAt(null);
                sla.restartResolutionClock(ticket, now);
            }
            default -> {
                // TRIAGED has no side effects; OPEN is never a target.
            }
        }
        ticket.setStatus(target);
        history.record(ticket, actor, HistoryAction.STATUS_CHANGED, from, target);
        events.publishEvent(new TicketEvent.StatusChanged(ticket.getId(), actor.id(), from, target, UUID.randomUUID()));
    }

    /** First response: the first public reply from support, or the moment work starts. */
    public void markFirstResponse(Ticket ticket, Instant now) {
        if (ticket.getFirstRespondedAt() == null) {
            if (SlaCalculator.isResponseOverdue(ticket, now)) {
                ticket.setResponseBreached(true);
            }
            ticket.setFirstRespondedAt(now);
        }
    }
}
