package com.resolveiq.service;

import static com.resolveiq.TestData.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.resolveiq.TestData;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.HistoryAction;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.service.event.TicketEvent;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class TicketWorkflowTest {

    private final SlaService sla = mock();
    private final TicketHistoryRecorder history = mock();
    private final ApplicationEventPublisher events = mock();
    private final TicketWorkflow workflow = new TicketWorkflow(sla, history, events, Clock.fixed(NOW, ZoneOffset.UTC));
    private final AuthenticatedUser engineer = TestData.principal(RoleName.SUPPORT_ENGINEER);

    private Ticket ticket(TicketStatus status) {
        return TestData.ticket(TestData.user(UUID.randomUUID(), RoleName.EMPLOYEE), TestData.user(engineer), status);
    }

    @Test
    void startingWorkCountsAsFirstResponse() {
        Ticket t = ticket(TicketStatus.ASSIGNED);
        workflow.transition(t, TicketStatus.IN_PROGRESS, engineer);
        assertThat(t.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(t.getFirstRespondedAt()).isEqualTo(NOW);
        verify(history).record(t, engineer, HistoryAction.STATUS_CHANGED, TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS);
        verify(events).publishEvent(any(TicketEvent.StatusChanged.class));
    }

    @Test
    void refusesAnIllegalTransitionWithoutSideEffects() {
        Ticket t = ticket(TicketStatus.OPEN);
        assertThatThrownBy(() -> workflow.transition(t, TicketStatus.CLOSED, engineer)).isInstanceOf(BusinessRuleException.class);
        assertThat(t.getStatus()).isEqualTo(TicketStatus.OPEN);
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void cannotResolveWithoutResolutionNotes() {
        Ticket t = ticket(TicketStatus.IN_PROGRESS);
        assertThatThrownBy(() -> workflow.transition(t, TicketStatus.RESOLVED, engineer))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("Resolution notes");
        t.setResolutionNotes("Updated the client");
        workflow.transition(t, TicketStatus.RESOLVED, engineer);
        assertThat(t.getResolvedAt()).isEqualTo(NOW);
        assertThat(t.isResolutionBreached()).isFalse();
    }

    @Test
    void lateResolutionIsRecordedEvenIfTheSchedulerHasNotRun() {
        Ticket t = ticket(TicketStatus.IN_PROGRESS);
        t.setResolutionNotes("Done");
        t.setResolutionDueAt(NOW.minusSeconds(1));
        workflow.transition(t, TicketStatus.RESOLVED, engineer);
        assertThat(t.isResolutionBreached()).isTrue();
    }

    @Test
    void pausesAndResumesTheSlaClockAroundWaiting() {
        Ticket t = ticket(TicketStatus.IN_PROGRESS);
        workflow.transition(t, TicketStatus.WAITING_FOR_USER, engineer);
        verify(sla).pause(t, NOW);
        workflow.transition(t, TicketStatus.IN_PROGRESS, engineer);
        verify(sla).resume(t, NOW);
    }

    @Test
    void reopeningClearsCompletionAndRestartsTheClock() {
        Ticket t = ticket(TicketStatus.CLOSED);
        t.setResolvedAt(NOW);
        t.setClosedAt(NOW);
        workflow.transition(t, TicketStatus.REOPENED, engineer);
        assertThat(t.getResolvedAt()).isNull();
        assertThat(t.getClosedAt()).isNull();
        verify(sla).restartResolutionClock(t, NOW);
    }
}
