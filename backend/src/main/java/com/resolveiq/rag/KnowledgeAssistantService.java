package com.resolveiq.rag;

import com.resolveiq.ai.AiExecutionService;
import com.resolveiq.ai.AiOutcome;
import com.resolveiq.ai.AnswerResult;
import com.resolveiq.dto.KnowledgeDtos.AnswerResponse;
import com.resolveiq.dto.KnowledgeDtos.AskRequest;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.entity.RetrievalHistory;
import com.resolveiq.rag.KnowledgeSearchService.SearchResult;
import com.resolveiq.repository.RetrievalHistoryRepository;
import com.resolveiq.security.AuthenticatedUser;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Retrieval-augmented question answering. If nothing relevant is found the model is not even asked:
 * the surest way to stop it inventing an answer.
 */
@Service
@RequiredArgsConstructor
public class KnowledgeAssistantService {

    static final String UNKNOWN = "I could not find this in the knowledge base, so I will not guess. "
            + "Try different wording, or create a support ticket and an engineer will help you.";

    private final KnowledgeSearchService search;
    private final AiExecutionService ai;
    private final RetrievalHistoryRepository history;

    public AnswerResponse ask(AskRequest request, AuthenticatedUser user) {
        long started = System.nanoTime();
        String question = request.question().trim();
        SearchResult evidence = search.search(question, request.category(), user);

        String answer = UNKNOWN;
        boolean grounded = false;
        String provider = null;
        List<SourceReference> sources = List.of();
        if (!evidence.chunks().isEmpty()) {
            AiOutcome<AnswerResult> outcome = ai.execute("knowledge-answer", p -> p.answer(question, evidence.chunks()));
            provider = outcome.provider();
            grounded = outcome.value().answered();
            if (grounded) {
                answer = outcome.value().answer();
                sources = evidence.references(outcome.value().sourceNumbers());
            }
        }
        RetrievalHistory saved = history.save(RetrievalHistory.builder().userId(user.id()).question(question)
                .answer(answer).grounded(grounded).topScore(evidence.topScore()).sources(sources).provider(provider)
                .searchMode(evidence.mode()).latencyMs((System.nanoTime() - started) / 1_000_000).build());
        return toResponse(saved);
    }

    public PageResponse<AnswerResponse> history(int page, int size, AuthenticatedUser user) {
        return PageResponse.of(history.findByUserIdOrderByCreatedAtDesc(user.id(), PageRequest.of(page, size)),
                KnowledgeAssistantService::toResponse);
    }

    private static AnswerResponse toResponse(RetrievalHistory h) {
        return new AnswerResponse(h.getId(), h.getQuestion(), h.getAnswer(), h.isGrounded(), h.getTopScore(),
                h.getSources(), h.getProvider(), h.getSearchMode(), h.getLatencyMs(), h.getCreatedAt());
    }
}
