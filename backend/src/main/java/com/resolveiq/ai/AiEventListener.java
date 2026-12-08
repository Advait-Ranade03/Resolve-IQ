package com.resolveiq.ai;

import com.resolveiq.embedding.TicketEmbeddingService;
import com.resolveiq.rag.KnowledgeIndexingService;
import com.resolveiq.service.event.TicketContentChanged;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Starts background AI work once the triggering transaction has committed. */
@Component
@RequiredArgsConstructor
public class AiEventListener {

    private final RecommendationProcessor processor;
    private final TicketEmbeddingService ticketEmbeddings;
    private final KnowledgeIndexingService indexing;

    @Async("aiWorkerExecutor")
    @TransactionalEventListener
    public void on(RecommendationQueue.Requested event) {
        processor.process(event.recommendationId());
    }

    @Async("aiWorkerExecutor")
    @TransactionalEventListener
    public void on(TicketContentChanged event) {
        ticketEmbeddings.refresh(event.ticketId());
    }

    @Async("aiWorkerExecutor")
    @TransactionalEventListener
    public void on(KnowledgeIndexingService.IndexingRequested event) {
        indexing.index(event.documentId());
    }
}
