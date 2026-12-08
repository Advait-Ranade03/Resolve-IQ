package com.resolveiq.ai;

import com.resolveiq.dto.AiDtos.AiStatusResponse;
import com.resolveiq.embedding.EmbeddingService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.stereotype.Service;

/** Tells the UI whether answers currently come from the model or from the fallback. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiStatusService {

    private static final Duration CACHE = Duration.ofSeconds(20);

    private final AiProviderFactory providers;
    private final AiExecutionService execution;
    private final EmbeddingService embeddings;
    private final OllamaApi ollama;
    private final TimeLimiter timeLimiter;
    private volatile AiStatusResponse cached;

    public AiStatusResponse status() {
        AiStatusResponse current = cached;
        if (current == null || current.checkedAt().plus(CACHE).isBefore(Instant.now())) {
            current = check();
            cached = current;
        }
        return current;
    }

    private AiStatusResponse check() {
        AiProvider primary = providers.primary();
        if (!providers.usesModel()) {
            return new AiStatusResponse(primary.name(), primary.model(), null, false, false,
                    "Running on the rule-based engine (AI_PROVIDER=rule-based)", Instant.now());
        }
        boolean chat = false;
        boolean embedding = false;
        String message;
        try {
            List<String> installed = timeLimiter.call(() -> ollama.listModels().models().stream()
                    .map(OllamaApi.Model::name).toList(), Duration.ofSeconds(3));
            chat = isInstalled(installed, primary.model()) && !execution.isCircuitOpen();
            embedding = isInstalled(installed, embeddings.semanticModel());
            message = chat && embedding ? "All models are available"
                    : "Ollama is running, but a model is missing or failing. Run: ollama pull <model>";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            message = "Status check interrupted";
        } catch (Exception e) {
            log.debug("Ollama status check failed", e);
            message = "Ollama is not reachable. The rule-based engine and keyword search are used instead.";
        }
        return new AiStatusResponse(primary.name(), primary.model(), embeddings.semanticModel(), chat, embedding,
                message, Instant.now());
    }

    private static boolean isInstalled(List<String> installed, String model) {
        return installed.stream().anyMatch(name -> name.equals(model) || name.equals(model + ":latest"));
    }
}
