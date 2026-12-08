package com.resolveiq.service;

import com.resolveiq.ai.RecommendationQueue;
import com.resolveiq.dto.AiDtos.AnalysisItem;
import com.resolveiq.dto.AiDtos.DecisionRequest;
import com.resolveiq.dto.AiDtos.RecommendationResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.dto.TicketDtos.TicketRef;
import com.resolveiq.entity.AiFeedback;
import com.resolveiq.entity.AiRecommendation;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.HistoryAction;
import com.resolveiq.enums.RecommendationDecision;
import com.resolveiq.enums.RecommendationStatus;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.exception.InvalidRequestException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.mapper.RecommendationMapper;
import com.resolveiq.repository.AiFeedbackRepository;
import com.resolveiq.repository.AiRecommendationRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.TicketAccessPolicy;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The boundary between suggestion and decision. A recommendation changes a ticket only through
 * {@link #decide}, only when called by a person allowed to work on it, and that person is recorded.
 */
@Service
@RequiredArgsConstructor
public class RecommendationService {

    private final AiRecommendationRepository recommendations;
    private final AiFeedbackRepository feedback;
    private final UserRepository users;
    private final TicketService ticketService;
    private final TicketAccessPolicy access;
    private final TicketHistoryRecorder history;
    private final RecommendationQueue queue;
    private final RecommendationMapper mapper;

    @Transactional(readOnly = true)
    public List<RecommendationResponse> forTicket(UUID ticketId, AuthenticatedUser user) {
        ticketService.loadVisible(ticketId, user);
        List<AiRecommendation> found = recommendations.findByTicketIdOrderByCreatedAtDesc(ticketId);
        Map<UUID, List<AiFeedback>> byRecommendation = feedback
                .findByRecommendationIdInOrderByCreatedAt(found.stream().map(AiRecommendation::getId).toList()).stream()
                .collect(Collectors.groupingBy(f -> f.getRecommendation().getId()));
        return found.stream().map(r -> mapper.toResponse(r, byRecommendation.getOrDefault(r.getId(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<AnalysisItem> triageOverview(int page, int size) {
        return PageResponse.of(recommendations.findByTypeOrderByCreatedAtDesc(RecommendationType.TRIAGE,
                PageRequest.of(page, size)), r -> {
            Ticket t = r.getTicket();
            return new AnalysisItem(new TicketRef(t.getId(), t.reference(), t.getTitle()), t.getStatus(),
                    t.getCategory(), t.getPriority(), mapper.toResponse(r, List.of()));
        });
    }

    /** Returns immediately with a PENDING recommendation; the client polls until it is ready. */
    @Transactional
    public RecommendationResponse request(UUID ticketId, RecommendationType type, AuthenticatedUser actor) {
        Ticket ticket = ticketService.loadVisible(ticketId, actor);
        access.requireTriage(actor, ticket);
        if (ticket.getStatus().isFinished()) {
            throw new BusinessRuleException("This ticket is already resolved");
        }
        if (recommendations.existsByTicketIdAndTypeAndStatusIn(ticketId, type,
                List.of(RecommendationStatus.PENDING, RecommendationStatus.PROCESSING))) {
            throw new BusinessRuleException("An analysis of this ticket is already running");
        }
        return mapper.toResponse(queue.enqueue(ticket, type), List.of());
    }

    @Transactional
    public RecommendationResponse decide(UUID id, DecisionRequest request, AuthenticatedUser actor) {
        AiRecommendation r = recommendations.findWithTicketById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Recommendation", id));
        Ticket ticket = r.getTicket();
        access.requireTriage(actor, ticket);
        if (!r.getStatus().isReady()) {
            throw new BusinessRuleException("This recommendation is not ready yet");
        }
        if (r.getDecision() != RecommendationDecision.PENDING) {
            throw new BusinessRuleException("This recommendation was already " + r.getDecision().name().toLowerCase());
        }
        String editedContent = null;
        HistoryAction action = switch (request.decision()) {
            case PENDING -> throw new InvalidRequestException("Choose to accept, edit or reject the suggestion");
            case REJECTED -> HistoryAction.AI_REJECTED;
            case ACCEPTED -> {
                accept(r, ticket, actor);
                yield HistoryAction.AI_ACCEPTED;
            }
            case EDITED -> {
                editedContent = applyEdited(r, ticket, request, actor);
                yield HistoryAction.AI_EDITED;
            }
        };
        r.setDecision(request.decision());
        AiFeedback saved = feedback.save(AiFeedback.builder().recommendation(r)
                .user(users.findById(actor.id()).orElseThrow(() -> ResourceNotFoundException.of("User", actor.id())))
                .decision(request.decision()).editedContent(editedContent).comment(request.comment()).build());
        history.record(ticket, actor, action, null, r.getType());
        return mapper.toResponse(r, List.of(saved));
    }

    private void accept(AiRecommendation r, Ticket ticket, AuthenticatedUser actor) {
        if (r.getType() == RecommendationType.TRIAGE) {
            ticketService.applyClassification(ticket, r.getSuggestedCategory(), r.getSuggestedPriority(),
                    r.getSuggestedTeam(), actor);
        } else {
            recordDraft(ticket, r.getRecommendedResolution(), actor);
        }
    }

    private String applyEdited(AiRecommendation r, Ticket ticket, DecisionRequest request, AuthenticatedUser actor) {
        if (r.getType() == RecommendationType.TRIAGE) {
            if (request.category() == null || request.priority() == null || request.supportTeam() == null) {
                throw new InvalidRequestException("Category, priority and team are required when editing a suggestion");
            }
            ticketService.applyClassification(ticket, request.category(), request.priority(), request.supportTeam(), actor);
            return "category=%s, priority=%s, team=%s"
                    .formatted(request.category(), request.priority(), request.supportTeam());
        }
        if (request.editedResolution() == null || request.editedResolution().isBlank()) {
            throw new InvalidRequestException("Enter the edited resolution text");
        }
        recordDraft(ticket, request.editedResolution().trim(), actor);
        return request.editedResolution().trim();
    }

    /** Pre-fills the resolution notes. The engineer still has to resolve the ticket. */
    private void recordDraft(Ticket ticket, String text, AuthenticatedUser actor) {
        if (ticket.getStatus().isFinished()) {
            throw new BusinessRuleException("This ticket is already resolved");
        }
        ticketService.recordResolutionNotes(ticket, text, actor);
    }
}
