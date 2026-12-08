package com.resolveiq.notification;

import static com.resolveiq.TestData.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.resolveiq.TestData;
import com.resolveiq.config.AppProperties;
import com.resolveiq.entity.Ticket;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.repository.NotificationRepository;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.service.event.TicketEvent;
import com.resolveiq.service.event.TicketEvent.SlaTarget;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NotificationServiceTest {

    private final NotificationRepository repository = mock();
    private final TicketRepository tickets = mock();
    private final UserRepository users = mock();
    private final AppProperties properties = mock();
    private final NotificationService service = new NotificationService(repository, tickets, users, properties,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private final User requester = TestData.user(UUID.randomUUID(), RoleName.EMPLOYEE);
    private final User engineer = TestData.user(UUID.randomUUID(), RoleName.SUPPORT_ENGINEER);
    private final User admin = TestData.user(UUID.randomUUID(), RoleName.ADMIN);
    private final Ticket ticket = TestData.ticket(requester, engineer, TicketStatus.IN_PROGRESS);

    @BeforeEach
    void setUp() {
        when(properties.mail()).thenReturn(new AppProperties.Mail(false, "x@y.example", 3));
        when(tickets.findWithDetailsById(ticket.getId())).thenReturn(Optional.of(ticket));
        when(users.findActiveByRole(RoleName.ADMIN)).thenReturn(List.of(admin));
        when(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(1);
    }

    private void verifyNotified(User user, TicketEvent event) {
        verify(repository).insertIfAbsent(eq(user.getId()), eq(ticket.getId()), any(), any(), any(), eq(event.key()), any(), any());
    }

    private void verifyNotNotified(User user) {
        verify(repository, never()).insertIfAbsent(eq(user.getId()), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void nobodyIsToldAboutTheirOwnAction() {
        var event = new TicketEvent.Commented(ticket.getId(), engineer.getId(), UUID.randomUUID(), false);
        assertThat(service.process(event)).isEqualTo(1);
        verifyNotified(requester, event);
        verifyNotNotified(engineer);
    }

    @Test
    void internalNotesNeverReachTheRequester() {
        service.process(new TicketEvent.Commented(ticket.getId(), admin.getId(), UUID.randomUUID(), true));
        verifyNotNotified(requester);
    }

    @Test
    void aMissedTargetIsEscalatedToAssigneeAndAdministrators() {
        var event = new TicketEvent.SlaBreached(ticket.getId(), SlaTarget.RESOLUTION, NOW);
        assertThat(service.process(event)).isEqualTo(2);
        verifyNotified(engineer, event);
        verifyNotified(admin, event);
    }

    @Test
    void theSameWarningAlwaysHasTheSameKeyAndANewDeadlineANewOne() {
        var first = new TicketEvent.SlaWarning(ticket.getId(), SlaTarget.RESPONSE, NOW);
        assertThat(first.key()).isEqualTo(new TicketEvent.SlaWarning(ticket.getId(), SlaTarget.RESPONSE, NOW).key())
                .isNotEqualTo(new TicketEvent.SlaWarning(ticket.getId(), SlaTarget.RESPONSE, NOW.plusSeconds(60)).key());
    }

    @Test
    void inactiveUsersAreSkipped() {
        requester.setActive(false);
        service.process(new TicketEvent.StatusChanged(ticket.getId(), engineer.getId(), TicketStatus.ASSIGNED,
                TicketStatus.IN_PROGRESS, UUID.randomUUID()));
        verifyNotNotified(requester);
    }
}
