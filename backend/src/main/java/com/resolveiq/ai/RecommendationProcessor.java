package com.resolveiq.ai;

import com.resolveiq.entity.AiRecommendation;
import com.resolveiq.enums.RecommendationStatus;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.rag.KnowledgeSearchService;
import com.resolveiq.rag.KnowledgeSearchService.SearchResult;
import com.resolveiq.repository.AiRecommendationRepository;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Produces one queued recommendation. Database work happens in short transactions before and after the
 * model call; no connection is held while the model is thinking.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendationProcessor {

    private final AiRecommendationRepository repository;
    private final AiExecutionService ai;
    private final KnowledgeSearchService knowledge;
    private final TransactionTemplate transaction;

    private record Job(RecommendationType type, TicketContext ticket) {
    }

    public void process(UUID id) {
        // Only one worker can move a row from PENDING to PROCESSING, so no job runs twice.
        Integer claimed = transaction.execute(tx -> repository.claim(id, Instant.now()));
        if (claimed == null || claimed == 0) {
            return;
        }
        try {
            Job job = transaction.execute(tx -> {
                AiRecommendation r = repository.findWithTicketById(id).orElseThrow();
                return new Job(r.getType(), new TicketContext(r.getTicket().getTitle(), r.getTicket().getDescription()));
            });
            switch (job.type()) {
                case TRIAGE -> triage(id, job.ticket());
                case RESOLUTION -> resolve(id, job.ticket());
            }
        } catch (RuntimeException e) {
            log.error("Recommendation {} failed", id, e);
            update(id, r -> {
                r.setStatus(RecommendationStatus.FAILED);
                r.setErrorMessage("The analysis could not be completed");
            });
        }
    }

    private void triage(UUID id, TicketContext ticket) {
        AiOutcome<TriageResult> outcome = ai.execute("triage", p -> p.triage(ticket));
        TriageResult result = outcome.value();
        update(id, r -> {
            r.setSuggestedCategory(result.category());
            r.setSuggestedPriority(result.priority());
            r.setSeverity(result.severity());
            r.setSuggestedTeam(result.supportTeam());
            r.setKeywords(result.keywords());
            r.setSummary(result.summary());
            r.setTroubleshootingSteps(result.troubleshootingSteps());
            r.setConfidence(result.confidence());
            applyOutcome(r, outcome);
        });
    }

    private void resolve(UUID id, TicketContext ticket) {
        SearchResult evidence = knowledge.searchAsStaff(ticket.title() + "\n" + ticket.description());
        AiOutcome<ResolutionResult> outcome = ai.execute("resolution", p -> p.resolve(ticket, evidence.chunks()));
        ResolutionResult result = outcome.value();
        update(id, r -> {
            r.setSummary(result.summary());
            r.setPossibleCauses(result.possibleCauses());
            r.setTroubleshootingSteps(result.troubleshootingSteps());
            r.setRecommendedResolution(result.recommendedResolution());
            r.setReasoning(result.reasoning());
            r.setSources(evidence.references(result.sourceNumbers()));
            r.setConfidence(result.confidence());
            applyOutcome(r, outcome);
        });
    }

    private static void applyOutcome(AiRecommendation r, AiOutcome<?> outcome) {
        r.setStatus(outcome.fallback() ? RecommendationStatus.FALLBACK : RecommendationStatus.COMPLETED);
        r.setProvider(outcome.provider());
        r.setModel(outcome.model());
        r.setAttempts(outcome.attempts());
        r.setLatencyMs(outcome.latencyMs());
        r.setErrorMessage(outcome.error());
    }

    private void update(UUID id, Consumer<AiRecommendation> change) {
        transaction.executeWithoutResult(tx -> repository.findById(id).ifPresent(change));
    }
}
