package com.resolveiq.embedding;

import com.resolveiq.ai.AiProviderFactory;
import com.resolveiq.ai.CircuitBreaker;
import com.resolveiq.ai.TimeLimiter;
import com.resolveiq.config.AppProperties;
import com.resolveiq.embedding.EmbeddingProvider.Purpose;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** Lexical vectors are always available; semantic ones only while the embedding model is. */
@Slf4j
@Service
public class EmbeddingService {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final HashingEmbeddingProvider lexical;
    private final OllamaEmbeddingProvider semantic;
    private final AiProviderFactory providers;
    private final TimeLimiter timeLimiter;
    private final CircuitBreaker circuit;

    public EmbeddingService(HashingEmbeddingProvider lexical, OllamaEmbeddingProvider semantic,
                            AiProviderFactory providers, TimeLimiter timeLimiter, AppProperties properties, Clock clock) {
        this.lexical = lexical;
        this.semantic = semantic;
        this.providers = providers;
        this.timeLimiter = timeLimiter;
        this.circuit = new CircuitBreaker(properties.ai().circuitFailureThreshold(),
                properties.ai().circuitCooldown(), clock);
    }

    public float[] lexical(String text) {
        return lexical.embed(List.of(text), Purpose.DOCUMENT).getFirst();
    }

    public String semanticModel() {
        return semantic.model();
    }

    public boolean isSemanticEnabled() {
        return providers.usesModel();
    }

    public Optional<float[]> semantic(String text, Purpose purpose) {
        return semantic(List.of(text), purpose).map(List::getFirst);
    }

    /** Empty when the model is disabled, unreachable or returned something unusable. */
    public Optional<List<float[]>> semantic(List<String> texts, Purpose purpose) {
        if (!isSemanticEnabled() || texts.isEmpty() || !circuit.tryAcquire()) {
            return Optional.empty();
        }
        try {
            List<float[]> vectors = timeLimiter.call(() -> semantic.embed(texts, purpose), TIMEOUT);
            circuit.recordSuccess();
            return Optional.of(vectors);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            circuit.recordFailure();
            log.warn("Semantic embedding unavailable ({}: {}); using lexical search", e.getClass().getSimpleName(),
                    e.getMessage());
        }
        return Optional.empty();
    }
}
