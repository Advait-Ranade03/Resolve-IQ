package com.resolveiq.ai;

import com.resolveiq.rag.RetrievedChunk;
import java.util.List;

/**
 * Strategy for producing recommendations. Implementations return validated results or throw; they
 * never touch tickets. Adding a vendor means adding one implementation and selecting it with
 * {@code app.ai.provider}.
 */
public interface AiProvider {

    /** Value of {@code app.ai.provider} that selects this implementation. */
    String name();

    String model();

    TriageResult triage(TicketContext ticket);

    ResolutionResult resolve(TicketContext ticket, List<RetrievedChunk> evidence);

    AnswerResult answer(String question, List<RetrievedChunk> evidence);
}
