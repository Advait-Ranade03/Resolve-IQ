package com.resolveiq.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.resolveiq.TestData;
import com.resolveiq.ai.AiExecutionService;
import com.resolveiq.ai.AiOutcome;
import com.resolveiq.ai.AnswerResult;
import com.resolveiq.dto.KnowledgeDtos.AnswerResponse;
import com.resolveiq.dto.KnowledgeDtos.AskRequest;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SearchMode;
import com.resolveiq.rag.KnowledgeSearchService.SearchResult;
import com.resolveiq.repository.RetrievalHistoryRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class KnowledgeAssistantServiceTest {

    private final KnowledgeSearchService search = mock();
    private final AiExecutionService ai = mock();
    private final RetrievalHistoryRepository history = mock();
    private final KnowledgeAssistantService service = new KnowledgeAssistantService(search, ai, history);

    @BeforeEach
    void setUp() {
        when(history.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private AnswerResponse ask(List<RetrievedChunk> found) {
        when(search.search(any(), any(), any())).thenReturn(new SearchResult(SearchMode.SEMANTIC, found));
        return service.ask(new AskRequest("How do I reset MFA?", null), TestData.principal(RoleName.EMPLOYEE));
    }

    private static RetrievedChunk chunk(String title) {
        return new RetrievedChunk(UUID.randomUUID(), title, "Heading", "Content of " + title, 0.8);
    }

    private void modelAnswers(AnswerResult result) {
        when(ai.execute(any(), any())).thenReturn(new AiOutcome<>(result, "model", "m", 1, 5, false, null));
    }

    @Test
    void doesNotAskTheModelWhenNothingRelevantWasFound() {
        AnswerResponse answer = ask(List.of());
        assertThat(answer.grounded()).isFalse();
        assertThat(answer.answer()).isEqualTo(KnowledgeAssistantService.UNKNOWN);
        assertThat(answer.sources()).isEmpty();
        verifyNoInteractions(ai);
        verify(history).save(any());
    }

    @Test
    void returnsTheAnswerWithExactlyTheCitedSources() {
        modelAnswers(new AnswerResult(true, "Use the portal [2]", List.of(2)));
        AnswerResponse answer = ask(List.of(chunk("First"), chunk("Second")));
        assertThat(answer.grounded()).isTrue();
        assertThat(answer.sources()).singleElement().satisfies(s -> {
            assertThat(s.number()).isEqualTo(2);
            assertThat(s.documentTitle()).isEqualTo("Second");
        });
    }

    @Test
    void replacesAnUnsupportedAnswerByAnHonestOne() {
        modelAnswers(new AnswerResult(false, "Probably somewhere in the settings", List.of()));
        assertThat(ask(List.of(chunk("First"))).answer()).isEqualTo(KnowledgeAssistantService.UNKNOWN);
    }
}
