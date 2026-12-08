package com.resolveiq;

import com.resolveiq.ai.AiProvider;
import com.resolveiq.ai.AnswerResult;
import com.resolveiq.ai.ResolutionResult;
import com.resolveiq.ai.TicketContext;
import com.resolveiq.ai.TriageResult;
import com.resolveiq.enums.Severity;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.rag.RetrievedChunk;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Plays the part of the language model, so no test needs Ollama. */
@TestConfiguration
public class StubAiConfig {

    @Bean
    AiProvider stubAiProvider() {
        return new AiProvider() {
            @Override
            public String name() {
                return "stub";
            }

            @Override
            public String model() {
                return "stub-model";
            }

            @Override
            public TriageResult triage(TicketContext ticket) {
                return new TriageResult(TicketCategory.NETWORK, TicketPriority.HIGH, Severity.MAJOR, List.of("vpn"),
                        "Stub summary", SupportTeam.NETWORK_OPERATIONS, List.of("Check the client"), 0.9);
            }

            @Override
            public ResolutionResult resolve(TicketContext ticket, List<RetrievedChunk> evidence) {
                return new ResolutionResult("Stub summary", List.of("Old client"), List.of("Update it"), "Update the client",
                        "See documentation", evidence.isEmpty() ? List.of() : List.of(1), 0.8);
            }

            @Override
            public AnswerResult answer(String question, List<RetrievedChunk> evidence) {
                return new AnswerResult(true, "Stub answer [1]", List.of(1));
            }
        };
    }
}
