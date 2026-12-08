package com.resolveiq.service;

import static com.resolveiq.TestData.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.resolveiq.TestData;
import com.resolveiq.ai.RecommendationQueue;
import com.resolveiq.dto.TicketDtos.CommentRequest;
import com.resolveiq.dto.TicketDtos.CreateTicketRequest;
import com.resolveiq.dto.TicketDtos.StatusRequest;
import com.resolveiq.dto.TicketDtos.UpdateTicketRequest;
import com.resolveiq.entity.Ticket;
import com.resolveiq.entity.TicketCategoryConfig;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.exception.InvalidRequestException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.mapper.TicketMapper;
import com.resolveiq.repository.TicketCategoryConfigRepository;
import com.resolveiq.repository.TicketCommentRepository;
import com.resolveiq.repository.TicketHistoryRepository;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.TicketAccessPolicy;
import com.resolveiq.service.event.TicketContentChanged;
import com.resolveiq.service.event.TicketEvent;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;

class TicketServiceTest {

    private final TicketRepository tickets = mock();
    private final TicketCommentRepository comments = mock();
    private final TicketCategoryConfigRepository categories = mock();
    private final UserRepository users = mock();
    private final TicketHistoryRecorder history = mock();
    private final SlaService sla = mock();
    private final RecommendationQueue queue = mock();
    private final ApplicationEventPublisher events = mock();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final TicketWorkflow workflow = new TicketWorkflow(sla, history, events, clock);
    private final TicketService service = new TicketService(tickets, comments, mock(TicketHistoryRepository.class), categories,
            users, new TicketAccessPolicy(), workflow, history, mock(TicketMapper.class), sla, queue, events, clock);

    private final AuthenticatedUser employee = TestData.principal(RoleName.EMPLOYEE);
    private final AuthenticatedUser engineer = TestData.principal(RoleName.SUPPORT_ENGINEER);
    private final AuthenticatedUser admin = TestData.principal(RoleName.ADMIN);

    @BeforeEach
    void storeUsers() {
        for (AuthenticatedUser p : new AuthenticatedUser[] {employee, engineer, admin}) {
            User stored = TestData.user(p);
            when(users.findWithDetailsById(p.id())).thenReturn(Optional.of(stored));
        }
        when(comments.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private Ticket stored(TicketStatus status, AuthenticatedUser assignee) {
        Ticket t = TestData.ticket(TestData.user(employee), assignee == null ? null : TestData.user(assignee), status);
        when(tickets.findWithDetailsById(t.getId())).thenReturn(Optional.of(t));
        return t;
    }

    @Test
    void createsATicketAndQueuesAiAnalysisWithoutApplyingIt() {
        TicketCategoryConfig config = new TicketCategoryConfig();
        config.setActive(true);
        config.setDefaultTeam(SupportTeam.SERVICE_DESK);
        when(categories.findByCode(TicketCategory.OTHER)).thenReturn(Optional.of(config));
        when(tickets.nextTicketNumber()).thenReturn(1042L);

        service.create(new CreateTicketRequest("  Something broke ", "It does not work any more", null, null), employee);

        ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
        verify(tickets).save(saved.capture());
        Ticket t = saved.getValue();
        assertThat(t.reference()).isEqualTo("INC-1042");
        assertThat(t.getTitle()).isEqualTo("Something broke");
        assertThat(t.getStatus()).isEqualTo(TicketStatus.OPEN);
        assertThat(t.getCategory()).isEqualTo(TicketCategory.OTHER);
        assertThat(t.getPriority()).isEqualTo(TicketPriority.MEDIUM);
        verify(sla).startClock(t, NOW);
        verify(queue).enqueue(t, RecommendationType.TRIAGE);
        verify(events).publishEvent(any(TicketEvent.Created.class));
        verify(events).publishEvent(any(TicketContentChanged.class));
    }

    @Test
    void anotherEmployeesTicketLooksAsIfItDidNotExist() {
        Ticket t = stored(TicketStatus.OPEN, null);
        assertThatThrownBy(() -> service.get(t.getId(), TestData.principal(RoleName.EMPLOYEE)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void anEngineerCanClaimAnUnassignedTicket() {
        Ticket t = stored(TicketStatus.OPEN, null);
        service.assign(t.getId(), engineer.id(), engineer);
        assertThat(t.isAssignedTo(engineer.id())).isTrue();
        assertThat(t.getStatus()).isEqualTo(TicketStatus.ASSIGNED);
        verify(events).publishEvent(any(TicketEvent.Assigned.class));
    }

    @Test
    void anEngineerCannotTakeOrHandOutTickets() {
        Ticket unassigned = stored(TicketStatus.OPEN, null);
        assertThatThrownBy(() -> service.assign(unassigned.getId(), UUID.randomUUID(), engineer))
                .isInstanceOf(AccessDeniedException.class);
        Ticket taken = stored(TicketStatus.ASSIGNED, TestData.principal(RoleName.SUPPORT_ENGINEER));
        assertThatThrownBy(() -> service.assign(taken.getId(), engineer.id(), engineer))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void ticketsCanOnlyBeAssignedToEngineers() {
        Ticket t = stored(TicketStatus.OPEN, null);
        assertThatThrownBy(() -> service.assign(t.getId(), employee.id(), admin)).isInstanceOf(InvalidRequestException.class);
        assertThat(t.getAssignee()).isNull();
    }

    @Test
    void onlyTheAssignedEngineerResolves() {
        Ticket t = stored(TicketStatus.IN_PROGRESS, engineer);
        StatusRequest resolve = new StatusRequest(TicketStatus.RESOLVED, "Client updated");
        assertThatThrownBy(() -> service.changeStatus(t.getId(), resolve, TestData.principal(RoleName.SUPPORT_ENGINEER)))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.changeStatus(t.getId(), resolve, employee)).isInstanceOf(AccessDeniedException.class);
        service.changeStatus(t.getId(), resolve, engineer);
        assertThat(t.getStatus()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(t.getResolutionNotes()).isEqualTo("Client updated");
    }

    @Test
    void theRequesterMayReopenButNotClose() {
        Ticket t = stored(TicketStatus.RESOLVED, engineer);
        assertThatThrownBy(() -> service.changeStatus(t.getId(), new StatusRequest(TicketStatus.CLOSED, null), employee))
                .isInstanceOf(AccessDeniedException.class);
        service.changeStatus(t.getId(), new StatusRequest(TicketStatus.REOPENED, null), employee);
        assertThat(t.getStatus()).isEqualTo(TicketStatus.REOPENED);
    }

    @Test
    void theRequestersReplyEndsTheWaiting() {
        Ticket t = stored(TicketStatus.WAITING_FOR_USER, engineer);
        service.addComment(t.getId(), new CommentRequest("Version 5.9", false), employee);
        assertThat(t.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
    }

    @Test
    void anInternalNoteIsNotAFirstResponse() {
        Ticket t = stored(TicketStatus.ASSIGNED, engineer);
        service.addComment(t.getId(), new CommentRequest("Looks like the old client", true), engineer);
        assertThat(t.getFirstRespondedAt()).isNull();
        service.addComment(t.getId(), new CommentRequest("Which version do you use?", false), engineer);
        assertThat(t.getFirstRespondedAt()).isEqualTo(NOW);
    }

    @Test
    void employeesCannotWriteInternalNotes() {
        Ticket t = stored(TicketStatus.OPEN, null);
        assertThatThrownBy(() -> service.addComment(t.getId(), new CommentRequest("x", true), employee))
                .isInstanceOf(AccessDeniedException.class);
        verify(comments, never()).save(any());
    }

    @Test
    void anEditBasedOnAnOldVersionIsRefused() {
        Ticket t = stored(TicketStatus.OPEN, null);
        assertThatThrownBy(() -> service.update(t.getId(), new UpdateTicketRequest("New title", "New description", 7L), employee))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}
