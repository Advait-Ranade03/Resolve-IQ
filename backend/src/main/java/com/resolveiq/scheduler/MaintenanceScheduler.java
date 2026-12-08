package com.resolveiq.scheduler;

import com.resolveiq.ai.RecommendationProcessor;
import com.resolveiq.config.AppProperties;
import com.resolveiq.embedding.TicketEmbeddingService;
import com.resolveiq.notification.EmailDispatcher;
import com.resolveiq.rag.KnowledgeIndexingService;
import com.resolveiq.repository.AiRecommendationRepository;
import com.resolveiq.repository.KnowledgeDocumentRepository;
import com.resolveiq.repository.RefreshTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskExecutor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Self-healing: picks up whatever a crash, restart, full queue or unreachable service left undone. */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", matchIfMissing = true)
public class MaintenanceScheduler {

    private static final Duration GRACE = Duration.ofMinutes(1);
    private static final int BATCH = 50;

    private final AiRecommendationRepository recommendations;
    private final KnowledgeDocumentRepository documents;
    private final RefreshTokenRepository refreshTokens;
    private final RecommendationProcessor processor;
    private final KnowledgeIndexingService indexing;
    private final TicketEmbeddingService embeddings;
    private final EmailDispatcher emails;
    private final TaskExecutor aiExecutor;
    private final TransactionTemplate transaction;
    private final AppProperties properties;
    private final Clock clock;

    public MaintenanceScheduler(AiRecommendationRepository recommendations, KnowledgeDocumentRepository documents,
                                RefreshTokenRepository refreshTokens, RecommendationProcessor processor,
                                KnowledgeIndexingService indexing, TicketEmbeddingService embeddings,
                                EmailDispatcher emails, @Qualifier("aiWorkerExecutor") TaskExecutor aiExecutor,
                                TransactionTemplate transaction, AppProperties properties, Clock clock) {
        this.recommendations = recommendations;
        this.documents = documents;
        this.refreshTokens = refreshTokens;
        this.processor = processor;
        this.indexing = indexing;
        this.embeddings = embeddings;
        this.emails = emails;
        this.aiExecutor = aiExecutor;
        this.transaction = transaction;
        this.properties = properties;
        this.clock = clock;
    }

    /** Submitting a job twice is harmless: claiming the row decides who runs it. */
    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "${app.scheduling.maintenance-interval}")
    public void recoverAiWork() {
        Instant now = clock.instant();
        Instant stale = now.minus(properties.ai().staleAfter());
        transaction.executeWithoutResult(tx -> {
            recommendations.releaseStale(stale);
            documents.releaseStale(stale);
        });
        List<UUID> waiting = recommendations.findWaiting(now.minus(GRACE), PageRequest.ofSize(BATCH));
        waiting.forEach(id -> aiExecutor.execute(() -> processor.process(id)));
        documents.findWaiting(now.minus(GRACE), PageRequest.ofSize(BATCH))
                .forEach(id -> aiExecutor.execute(() -> indexing.index(id)));
    }

    @Scheduled(initialDelayString = "PT20S", fixedDelayString = "${app.scheduling.maintenance-interval}")
    public void backfillEmbeddings() {
        embeddings.backfill();
    }

    @Scheduled(initialDelayString = "PT45S", fixedDelayString = "${app.scheduling.maintenance-interval}")
    public void retryEmails() {
        emails.dispatch();
    }

    @Transactional
    @Scheduled(cron = "0 30 3 * * *", zone = "UTC")
    public void deleteExpiredSessions() {
        log.info("Deleted {} expired refresh tokens", refreshTokens.deleteExpired(clock.instant()));
    }
}
