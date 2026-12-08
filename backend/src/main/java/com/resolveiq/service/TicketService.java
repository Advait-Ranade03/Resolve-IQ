package com.resolveiq.service;

import com.resolveiq.ai.RecommendationQueue;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.dto.TicketDtos.ClassificationRequest;
import com.resolveiq.dto.TicketDtos.CommentRequest;
import com.resolveiq.dto.TicketDtos.CommentResponse;
import com.resolveiq.dto.TicketDtos.CreateTicketRequest;
import com.resolveiq.dto.TicketDtos.HistoryResponse;
import com.resolveiq.dto.TicketDtos.StatusRequest;
import com.resolveiq.dto.TicketDtos.TicketDetail;
import com.resolveiq.dto.TicketDtos.TicketFilter;
import com.resolveiq.dto.TicketDtos.TicketSummary;
import com.resolveiq.dto.TicketDtos.UpdateTicketRequest;
import com.resolveiq.entity.Ticket;
import com.resolveiq.entity.TicketCategoryConfig;
import com.resolveiq.entity.TicketComment;
import com.resolveiq.entity.User;
import com.resolveiq.enums.HistoryAction;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.exception.InvalidRequestException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.mapper.TicketMapper;
import com.resolveiq.repository.TicketCategoryConfigRepository;
import com.resolveiq.repository.TicketCommentRepository;
import com.resolveiq.repository.TicketHistoryRepository;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.repository.TicketSpecifications;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.TicketAccessPolicy;
import com.resolveiq.service.event.TicketContentChanged;
import com.resolveiq.service.event.TicketEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TicketService {

    private final TicketRepository tickets;
    private final TicketCommentRepository comments;
    private final TicketHistoryRepository historyRepository;
    private final TicketCategoryConfigRepository categories;
    private final UserRepository users;
    private final TicketAccessPolicy access;
    private final TicketWorkflow workflow;
    private final TicketHistoryRecorder history;
    private final TicketMapper mapper;
    private final SlaService sla;
    private final RecommendationQueue recommendations;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /**
     * Saves the ticket and returns at once. AI analysis and notifications start after commit, so an
     * unavailable model can neither delay nor prevent a report.
     */
    @Transactional
    public TicketDetail create(CreateTicketRequest request, AuthenticatedUser actor) {
        User requester = users.findWithDetailsById(actor.id())
                .orElseThrow(() -> ResourceNotFoundException.of("User", actor.id()));
        TicketCategory category = Optional.ofNullable(request.category()).orElse(TicketCategory.OTHER);
        TicketCategoryConfig config = categoryConfig(category);
        if (!config.isActive()) {
            throw new InvalidRequestException("The category '%s' is no longer in use".formatted(config.getDisplayName()));
        }
        Instant now = clock.instant();
        Ticket ticket = Ticket.builder()
                .ticketNumber(tickets.nextTicketNumber())
                .title(request.title().trim())
                .description(request.description().trim())
                .category(category)
                .priority(Optional.ofNullable(request.priority()).orElse(TicketPriority.MEDIUM))
                .supportTeam(config.getDefaultTeam())
                .requester(requester)
                .department(requester.getDepartment())
                .build();
        ticket.setCreatedAt(now);
        sla.startClock(ticket, now);
        tickets.save(ticket);
        history.record(ticket, actor, HistoryAction.CREATED, null, ticket.reference());
        recommendations.enqueue(ticket, RecommendationType.TRIAGE);
        events.publishEvent(new TicketContentChanged(ticket.getId()));
        events.publishEvent(new TicketEvent.Created(ticket.getId()));
        return mapper.toDetail(ticket, actor);
    }

    @Transactional(readOnly = true)
    public PageResponse<TicketSummary> search(TicketFilter filter, Pageable pageable, AuthenticatedUser user) {
        return PageResponse.of(tickets.findAll(TicketSpecifications.matching(filter, user, clock.instant()), pageable),
                mapper::toSummary);
    }

    @Transactional(readOnly = true)
    public TicketDetail get(UUID id, AuthenticatedUser user) {
        return mapper.toDetail(loadVisible(id, user), user);
    }

    @Transactional
    public TicketDetail update(UUID id, UpdateTicketRequest request, AuthenticatedUser actor) {
        Ticket ticket = loadVisible(id, actor);
        if (!access.canEdit(actor, ticket)) {
            throw new BusinessRuleException("This ticket can no longer be edited by you. Add a comment instead.");
        }
        if (ticket.getVersion() != request.version()) {
            throw new ObjectOptimisticLockingFailureException(Ticket.class, id);
        }
        String title = request.title().trim();
        String description = request.description().trim();
        if (!title.equals(ticket.getTitle()) || !description.equals(ticket.getDescription())) {
            history.record(ticket, actor, HistoryAction.EDITED, ticket.getTitle(), title);
            ticket.setTitle(title);
            ticket.setDescription(description);
            events.publishEvent(new TicketContentChanged(id));
        }
        return flushAndMap(ticket, actor);
    }

    @Transactional
    public TicketDetail classify(UUID id, ClassificationRequest request, AuthenticatedUser actor) {
        Ticket ticket = loadVisible(id, actor);
        access.requireTriage(actor, ticket);
        applyClassification(ticket, request.category(), request.priority(), request.supportTeam(), actor);
        return flushAndMap(ticket, actor);
    }

    /** Shared by manual triage and accepted AI suggestions: either way a person made the decision. */
    void applyClassification(Ticket ticket, TicketCategory category, TicketPriority priority, SupportTeam team,
                             AuthenticatedUser actor) {
        if (ticket.getStatus().isFinished()) {
            throw new BusinessRuleException("A finished ticket cannot be reclassified");
        }
        if (ticket.getCategory() != category) {
            history.record(ticket, actor, HistoryAction.CATEGORY_CHANGED, ticket.getCategory(), category);
            ticket.setCategory(category);
        }
        if (ticket.getSupportTeam() != team) {
            history.record(ticket, actor, HistoryAction.TEAM_CHANGED, ticket.getSupportTeam(), team);
            ticket.setSupportTeam(team);
        }
        if (ticket.getPriority() != priority) {
            history.record(ticket, actor, HistoryAction.PRIORITY_CHANGED, ticket.getPriority(), priority);
            ticket.setPriority(priority);
            sla.recalculate(ticket);
        }
        if (ticket.getStatus() == TicketStatus.OPEN) {
            workflow.transition(ticket, TicketStatus.TRIAGED, actor);
        }
    }

    /** Administrators assign anyone; engineers may only claim an unassigned ticket for themselves. */
    @Transactional
    public TicketDetail assign(UUID id, UUID assigneeId, AuthenticatedUser actor) {
        Ticket ticket = loadVisible(id, actor);
        boolean claiming = actor.isStaff() && ticket.getAssignee() == null && assigneeId.equals(actor.id());
        if (!actor.isAdmin() && !claiming) {
            throw new AccessDeniedException("Engineers can only claim unassigned tickets");
        }
        if (ticket.getStatus().isFinished() || ticket.getStatus() == TicketStatus.WAITING_FOR_USER) {
            throw new BusinessRuleException("A ticket that is %s cannot be reassigned".formatted(ticket.getStatus()));
        }
        User assignee = users.findWithDetailsById(assigneeId)
                .filter(u -> u.isActive() && u.roleNames().contains(RoleName.SUPPORT_ENGINEER))
                .orElseThrow(() -> new InvalidRequestException("Tickets can only be assigned to an active support engineer"));
        if (assignee.equals(ticket.getAssignee())) {
            return mapper.toDetail(ticket, actor);
        }
        history.record(ticket, actor, HistoryAction.ASSIGNED,
                ticket.getAssignee() == null ? null : ticket.getAssignee().getFullName(), assignee.getFullName());
        ticket.setAssignee(assignee);
        events.publishEvent(new TicketEvent.Assigned(id, actor.id(), assigneeId, UUID.randomUUID()));
        if (ticket.getStatus().canTransitionTo(TicketStatus.ASSIGNED)) {
            workflow.transition(ticket, TicketStatus.ASSIGNED, actor);
        }
        return flushAndMap(ticket, actor);
    }

    @Transactional
    public TicketDetail changeStatus(UUID id, StatusRequest request, AuthenticatedUser actor) {
        Ticket ticket = loadVisible(id, actor);
        if (!ticket.getStatus().canTransitionTo(request.status())) {
            throw new BusinessRuleException("A ticket cannot move from %s to %s"
                    .formatted(ticket.getStatus(), request.status()));
        }
        if (request.status() == TicketStatus.ASSIGNED) {
            throw new BusinessRuleException("Assign an engineer to move a ticket to ASSIGNED");
        }
        if (!access.canTransition(actor, ticket, request.status())) {
            throw new AccessDeniedException("You cannot move this ticket to " + request.status());
        }
        if (request.status() == TicketStatus.RESOLVED && request.resolutionNotes() != null
                && !request.resolutionNotes().isBlank()) {
            recordResolutionNotes(ticket, request.resolutionNotes().trim(), actor);
        }
        workflow.transition(ticket, request.status(), actor);
        return flushAndMap(ticket, actor);
    }

    void recordResolutionNotes(Ticket ticket, String notes, AuthenticatedUser actor) {
        if (!Objects.equals(ticket.getResolutionNotes(), notes)) {
            ticket.setResolutionNotes(notes);
            history.record(ticket, actor, HistoryAction.RESOLUTION_RECORDED, null, notes);
        }
    }

    /** Links two tickets on a person's say-so. Both stay open and separate; nothing is merged. */
    @Transactional
    public TicketDetail markDuplicate(UUID id, UUID duplicateOfId, AuthenticatedUser actor) {
        Ticket ticket = loadVisible(id, actor);
        access.requireTriage(actor, ticket);
        if (duplicateOfId == null) {
            if (ticket.getDuplicateOf() != null) {
                history.record(ticket, actor, HistoryAction.UNMARKED_DUPLICATE, ticket.getDuplicateOf().reference(), null);
                ticket.setDuplicateOf(null);
            }
            return flushAndMap(ticket, actor);
        }
        Ticket original = loadVisible(duplicateOfId, actor);
        if (original.equals(ticket)) {
            throw new InvalidRequestException("A ticket cannot be a duplicate of itself");
        }
        // One level only: always pointing at the original rules out chains and cycles.
        if (original.getDuplicateOf() != null) {
            throw new BusinessRuleException("%s is itself a duplicate of %s. Link to that ticket instead."
                    .formatted(original.reference(), original.getDuplicateOf().reference()));
        }
        if (tickets.exists((root, q, cb) -> cb.equal(root.get("duplicateOf").get("id"), id))) {
            throw new BusinessRuleException("Other tickets are already linked to %s as their original"
                    .formatted(ticket.reference()));
        }
        ticket.setDuplicateOf(original);
        history.record(ticket, actor, HistoryAction.MARKED_DUPLICATE, null, original.reference());
        return flushAndMap(ticket, actor);
    }

    @Transactional(readOnly = true)
    public List<CommentResponse> comments(UUID id, AuthenticatedUser user) {
        loadVisible(id, user);
        return comments.findForTicket(id, user.isStaff()).stream().map(mapper::toResponse).toList();
    }

    @Transactional
    public CommentResponse addComment(UUID id, CommentRequest request, AuthenticatedUser actor) {
        Ticket ticket = loadVisible(id, actor);
        if (request.internal() && !actor.isStaff()) {
            throw new AccessDeniedException("Only support staff can write internal notes");
        }
        if (ticket.getStatus() == TicketStatus.CLOSED) {
            throw new BusinessRuleException("This ticket is closed. Reopen it to continue the conversation.");
        }
        User author = users.findWithDetailsById(actor.id())
                .orElseThrow(() -> ResourceNotFoundException.of("User", actor.id()));
        TicketComment comment = comments.save(TicketComment.builder().ticket(ticket).author(author)
                .body(request.body().trim()).internal(request.internal()).build());

        boolean byRequester = ticket.isRequestedBy(actor.id());
        if (!request.internal()) {
            history.record(ticket, actor, HistoryAction.COMMENTED, null, null);
            if (actor.isStaff() && !byRequester) {
                workflow.markFirstResponse(ticket, clock.instant());
            }
            // The answer support was waiting for has arrived, so the SLA clock must run again.
            if (byRequester && ticket.getStatus() == TicketStatus.WAITING_FOR_USER) {
                workflow.transition(ticket, TicketStatus.IN_PROGRESS, actor);
            }
        }
        events.publishEvent(new TicketEvent.Commented(id, actor.id(), comment.getId(), request.internal()));
        return mapper.toResponse(comment);
    }

    @Transactional(readOnly = true)
    public List<HistoryResponse> history(UUID id, AuthenticatedUser user) {
        loadVisible(id, user);
        return historyRepository.findByTicketIdOrderByCreatedAt(id).stream()
                .filter(h -> user.isStaff() || isVisibleToRequester(h.getAction()))
                .map(mapper::toResponse).toList();
    }

    private static boolean isVisibleToRequester(HistoryAction action) {
        return switch (action) {
            case RESOLUTION_RECORDED, MARKED_DUPLICATE, UNMARKED_DUPLICATE, AI_ACCEPTED, AI_REJECTED, AI_EDITED,
                 SLA_BREACHED -> false;
            default -> true;
        };
    }

    Ticket loadVisible(UUID id, AuthenticatedUser user) {
        Ticket ticket = tickets.findWithDetailsById(id).orElseThrow(() -> ResourceNotFoundException.of("Ticket", id));
        access.requireView(user, ticket);
        return ticket;
    }

    private TicketCategoryConfig categoryConfig(TicketCategory category) {
        return categories.findByCode(category)
                .orElseThrow(() -> new IllegalStateException("No configuration for category " + category));
    }

    /** Flushing first makes the returned version number the one now stored. */
    private TicketDetail flushAndMap(Ticket ticket, AuthenticatedUser actor) {
        tickets.flush();
        return mapper.toDetail(ticket, actor);
    }
}
