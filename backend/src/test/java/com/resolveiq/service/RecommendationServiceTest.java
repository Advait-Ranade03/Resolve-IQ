package com.resolveiq.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.resolveiq.TestData;
import com.resolveiq.ai.RecommendationQueue;
import com.resolveiq.dto.AiDtos.DecisionRequest;
import com.resolveiq.entity.AiRecommendation;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.RecommendationDecision;
import com.resolveiq.enums.RecommendationStatus;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.mapper.RecommendationMapper;
import com.resolveiq.repository.AiFeedbackRepository;
import com.resolveiq.repository.AiRecommendationRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.TicketAccessPolicy;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

class RecommendationServiceTest {

    private final AiRecommendationRepository repository = mock();
    private final AiFeedbackRepository feedback = mock();
    private final UserRepository users = mock();
    private final TicketService ticketService = mock();
    private final RecommendationService service = new RecommendationService(repository, feedback, users, ticketService,
            new TicketAccessPolicy(), mock(TicketHistoryRecorder.class), mock(RecommendationQueue.class), new RecommendationMapper());

    private final AuthenticatedUser engineer = TestData.principal(RoleName.SUPPORT_ENGINEER);
    private final Ticket ticket = TestData.ticket(TestData.user(UUID.randomUUID(), RoleName.EMPLOYEE), TestData.user(engineer), TicketStatus.ASSIGNED);
    private final UUID id = UUID.randomUUID();
    private final AiRecommendation triage = AiRecommendation.builder().ticket(ticket).type(RecommendationType.TRIAGE)
            .status(RecommendationStatus.COMPLETED).suggestedCategory(TicketCategory.SECURITY)
            .suggestedPriority(TicketPriority.HIGH).suggestedTeam(SupportTeam.SECURITY_OPERATIONS).build();

    @BeforeEach
    void setUp() {
        when(repository.findWithTicketById(id)).thenReturn(Optional.of(triage));
        when(users.findById(engineer.id())).thenReturn(Optional.of(TestData.user(engineer)));
        when(feedback.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static DecisionRequest decision(RecommendationDecision d) {
        return new DecisionRequest(d, TicketCategory.ACCESS, TicketPriority.LOW, SupportTeam.IDENTITY_ACCESS, null, "why");
    }

    @Test
    void acceptingAppliesTheSuggestionInTheNameOfTheEngineer() {
        service.decide(id, decision(RecommendationDecision.ACCEPTED), engineer);
        verify(ticketService).applyClassification(ticket, TicketCategory.SECURITY, TicketPriority.HIGH, SupportTeam.SECURITY_OPERATIONS, engineer);
        assertThat(triage.getDecision()).isEqualTo(RecommendationDecision.ACCEPTED);
    }

    @Test
    void editingAppliesTheEngineersValuesAndKeepsTheOriginalSuggestion() {
        service.decide(id, decision(RecommendationDecision.EDITED), engineer);
        verify(ticketService).applyClassification(ticket, TicketCategory.ACCESS, TicketPriority.LOW, SupportTeam.IDENTITY_ACCESS, engineer);
        assertThat(triage.getSuggestedCategory()).isEqualTo(TicketCategory.SECURITY);
    }

    @Test
    void rejectingLeavesTheTicketAlone() {
        service.decide(id, decision(RecommendationDecision.REJECTED), engineer);
        verifyNoInteractions(ticketService);
        verify(feedback).save(any());
    }

    @Test
    void aSuggestionIsDecidedOnlyOnceAndOnlyWhenReady() {
        triage.setStatus(RecommendationStatus.PROCESSING);
        assertThatThrownBy(() -> service.decide(id, decision(RecommendationDecision.ACCEPTED), engineer)).isInstanceOf(BusinessRuleException.class);
        triage.setStatus(RecommendationStatus.COMPLETED);
        service.decide(id, decision(RecommendationDecision.REJECTED), engineer);
        assertThatThrownBy(() -> service.decide(id, decision(RecommendationDecision.ACCEPTED), engineer)).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void anEngineerWhoIsNotAssignedCannotDecide() {
        assertThatThrownBy(() -> service.decide(id, decision(RecommendationDecision.ACCEPTED), TestData.principal(RoleName.SUPPORT_ENGINEER)))
                .isInstanceOf(AccessDeniedException.class);
    }
}
