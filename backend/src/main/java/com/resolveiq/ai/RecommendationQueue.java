package com.resolveiq.ai;

import com.resolveiq.entity.AiRecommendation;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.repository.AiRecommendationRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Queues AI work as a PENDING row in the caller's transaction. The table is the source of truth:
 * work survives a restart because the maintenance job picks up whatever was left behind.
 */
@Component
@RequiredArgsConstructor
public class RecommendationQueue {

    private final AiRecommendationRepository repository;
    private final ApplicationEventPublisher events;

    public record Requested(UUID recommendationId) {
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public AiRecommendation enqueue(Ticket ticket, RecommendationType type) {
        AiRecommendation saved = repository.save(AiRecommendation.builder().ticket(ticket).type(type).build());
        events.publishEvent(new Requested(saved.getId()));
        return saved;
    }
}
