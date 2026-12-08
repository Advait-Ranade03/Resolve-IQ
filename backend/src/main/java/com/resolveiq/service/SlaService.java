package com.resolveiq.service;

import com.resolveiq.audit.AuditService;
import com.resolveiq.dto.ConfigDtos.SlaPolicyRequest;
import com.resolveiq.dto.ConfigDtos.SlaPolicyResponse;
import com.resolveiq.dto.TicketDtos.SlaState;
import com.resolveiq.entity.SlaPolicy;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.HistoryAction;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.repository.SlaPolicyRepository;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.service.SettingsService.Setting;
import com.resolveiq.service.event.TicketEvent;
import com.resolveiq.service.event.TicketEvent.SlaTarget;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SlaService {

    private static final int BATCH = 100;

    private final SlaPolicyRepository policies;
    private final TicketRepository tickets;
    private final TicketHistoryRecorder history;
    private final SettingsService settings;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public void startClock(Ticket ticket, Instant start) {
        SlaPolicy policy = policyFor(ticket.getPriority());
        ticket.setSlaStartedAt(start);
        ticket.setPausedSeconds(0);
        ticket.setResponseDueAt(SlaCalculator.responseDue(start, policy));
        ticket.setResolutionDueAt(SlaCalculator.resolutionDue(start, policy, Duration.ZERO));
    }

    /** A reopened ticket gets a fresh resolution target; its first response stays as it was. */
    public void restartResolutionClock(Ticket ticket, Instant start) {
        ticket.setSlaStartedAt(start);
        ticket.setPausedSeconds(0);
        ticket.setResolutionBreached(false);
        ticket.setResolutionDueAt(SlaCalculator.resolutionDue(start, policyFor(ticket.getPriority()), Duration.ZERO));
    }

    /** Applies the targets of the ticket's current priority, measured from the original start. */
    public void recalculate(Ticket ticket) {
        SlaPolicy policy = policyFor(ticket.getPriority());
        if (ticket.getFirstRespondedAt() == null) {
            ticket.setResponseDueAt(SlaCalculator.responseDue(ticket.getCreatedAt(), policy));
        }
        ticket.setResolutionDueAt(SlaCalculator.resolutionDue(ticket.getSlaStartedAt(), policy,
                Duration.ofSeconds(ticket.getPausedSeconds())));
        Instant now = clock.instant();
        // Lowering the priority can lift a breach; the scheduler flags new ones.
        if (!SlaCalculator.isResolutionOverdue(ticket, now)) {
            ticket.setResolutionBreached(false);
        }
        if (ticket.getFirstRespondedAt() == null && !SlaCalculator.isResponseOverdue(ticket, now)) {
            ticket.setResponseBreached(false);
        }
    }

    public void pause(Ticket ticket, Instant now) {
        ticket.setWaitingSince(now);
    }

    public void resume(Ticket ticket, Instant now) {
        if (ticket.getWaitingSince() != null) {
            long waited = Math.max(0, Duration.between(ticket.getWaitingSince(), now).toSeconds());
            ticket.setPausedSeconds(ticket.getPausedSeconds() + waited);
            ticket.setResolutionDueAt(ticket.getResolutionDueAt().plusSeconds(waited));
            ticket.setWaitingSince(null);
        }
    }

    public SlaState stateOf(Ticket ticket) {
        return SlaCalculator.state(ticket, clock.instant(), settings.get(Setting.SLA_WARNING_PERCENT));
    }

    /** Flags and escalates every newly overdue ticket. Returns how many were handled. */
    @Transactional
    public int escalateOverdue() {
        Instant now = clock.instant();
        List<Ticket> breached = tickets.lockNewlyBreached(now, Limit.of(BATCH));
        for (Ticket ticket : breached) {
            if (!ticket.isResponseBreached() && SlaCalculator.isResponseOverdue(ticket, now)) {
                ticket.setResponseBreached(true);
                escalate(ticket, SlaTarget.RESPONSE, ticket.getResponseDueAt(), now);
            }
            if (!ticket.isResolutionBreached() && SlaCalculator.isResolutionOverdue(ticket, now)) {
                ticket.setResolutionBreached(true);
                escalate(ticket, SlaTarget.RESOLUTION, ticket.getResolutionDueAt(), now);
            }
        }
        return breached.size();
    }

    private void escalate(Ticket ticket, SlaTarget target, Instant dueAt, Instant now) {
        ticket.setEscalationLevel(ticket.getEscalationLevel() + 1);
        ticket.setEscalatedAt(now);
        history.record(ticket, null, HistoryAction.SLA_BREACHED, null, target.name());
        events.publishEvent(new TicketEvent.SlaBreached(ticket.getId(), target, dueAt));
        log.warn("SLA {} target breached for {}", target, ticket.reference());
    }

    /** Safe to run as often as needed: the notification layer ignores warnings it has already sent. */
    @Transactional(readOnly = true)
    public void publishWarnings() {
        Instant now = clock.instant();
        double percent = settings.get(Setting.SLA_WARNING_PERCENT);
        for (Ticket t : tickets.findWithRunningSla(now)) {
            if (t.getFirstRespondedAt() == null
                    && SlaCalculator.isInWarningWindow(t.getCreatedAt(), t.getResponseDueAt(), now, percent)) {
                events.publishEvent(new TicketEvent.SlaWarning(t.getId(), SlaTarget.RESPONSE, t.getResponseDueAt()));
            }
            if (t.getWaitingSince() == null
                    && SlaCalculator.isInWarningWindow(t.getSlaStartedAt(), t.getResolutionDueAt(), now, percent)) {
                events.publishEvent(new TicketEvent.SlaWarning(t.getId(), SlaTarget.RESOLUTION, t.getResolutionDueAt()));
            }
        }
    }

    @Transactional(readOnly = true)
    public List<SlaPolicyResponse> listPolicies() {
        return policies.findAll().stream()
                .sorted(Comparator.comparing(SlaPolicy::getPriority).reversed())
                .map(p -> new SlaPolicyResponse(p.getPriority(), p.getResponseMinutes(), p.getResolutionMinutes()))
                .toList();
    }

    /** Applies to tickets created or reprioritised from now on; promises already made are kept. */
    @Transactional
    public List<SlaPolicyResponse> updatePolicy(TicketPriority priority, SlaPolicyRequest request, AuthenticatedUser actor) {
        SlaPolicy policy = policyFor(priority);
        policy.setResponseMinutes(request.responseMinutes());
        policy.setResolutionMinutes(request.resolutionMinutes());
        audit.record(actor, "SLA_POLICY_UPDATED", "SlaPolicy", priority,
                "response=%d min, resolution=%d min".formatted(request.responseMinutes(), request.resolutionMinutes()));
        return listPolicies();
    }

    private SlaPolicy policyFor(TicketPriority priority) {
        return policies.findByPriority(priority)
                .orElseThrow(() -> new IllegalStateException("No SLA policy configured for " + priority));
    }
}
