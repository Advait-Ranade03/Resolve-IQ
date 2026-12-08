package com.resolveiq.service;

import static com.resolveiq.TestData.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.resolveiq.TestData;
import com.resolveiq.audit.AuditService;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.HistoryAction;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.repository.SlaPolicyRepository;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.service.event.TicketEvent;
import com.resolveiq.service.event.TicketEvent.SlaTarget;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class SlaServiceTest {

    private final SlaPolicyRepository policies = mock();
    private final TicketRepository tickets = mock();
    private final TicketHistoryRecorder history = mock();
    private final SettingsService settings = mock();
    private final ApplicationEventPublisher events = mock();
    private final Ticket ticket = TestData.ticket(TestData.user(UUID.randomUUID(), RoleName.EMPLOYEE), null, TicketStatus.OPEN);

    private SlaService serviceAt(Duration afterNow) {
        return new SlaService(policies, tickets, history, settings, mock(AuditService.class), events,
                Clock.fixed(NOW.plus(afterNow), ZoneOffset.UTC));
    }

    @Test
    void waitingTimeMovesTheDeadline() {
        SlaService sla = serviceAt(Duration.ZERO);
        var due = ticket.getResolutionDueAt();
        sla.pause(ticket, NOW.plusSeconds(100));
        sla.resume(ticket, NOW.plusSeconds(700));
        assertThat(ticket.getResolutionDueAt()).isEqualTo(due.plusSeconds(600));
        assertThat(ticket.getPausedSeconds()).isEqualTo(600);
        assertThat(ticket.getWaitingSince()).isNull();
    }

    @Test
    void aNewPriorityIsMeasuredFromTheOriginalStartAndKeepsPausedTime() {
        when(policies.findByPriority(TicketPriority.CRITICAL)).thenReturn(Optional.of(TestData.policy(60, 240)));
        ticket.setPriority(TicketPriority.CRITICAL);
        ticket.setPausedSeconds(120);
        serviceAt(Duration.ofMinutes(30)).recalculate(ticket);
        assertThat(ticket.getResolutionDueAt()).isEqualTo(NOW.plus(Duration.ofMinutes(242)));
        assertThat(ticket.getResponseDueAt()).isEqualTo(NOW.plus(Duration.ofMinutes(60)));
    }

    @Test
    void escalatesEachMissedTargetOnce() {
        when(tickets.lockNewlyBreached(any(), any())).thenReturn(List.of(ticket));
        SlaService sla = serviceAt(Duration.ofHours(2)); // response due after 1 h, resolution after 8 h

        sla.escalateOverdue();
        assertThat(ticket.isResponseBreached()).isTrue();
        assertThat(ticket.isResolutionBreached()).isFalse();
        assertThat(ticket.getEscalationLevel()).isEqualTo(1);
        verify(events).publishEvent(new TicketEvent.SlaBreached(ticket.getId(), SlaTarget.RESPONSE, ticket.getResponseDueAt()));
        verify(history).record(eq(ticket), eq(null), eq(HistoryAction.SLA_BREACHED), eq(null), eq("RESPONSE"));

        sla.escalateOverdue();
        assertThat(ticket.getEscalationLevel()).isEqualTo(1);
        verifyNoMoreInteractions(events, history);
    }
}
