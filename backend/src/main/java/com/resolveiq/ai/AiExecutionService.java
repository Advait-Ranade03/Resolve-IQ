package com.resolveiq.ai;

import com.resolveiq.config.AppProperties;
import java.time.Clock;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Everything that can go wrong with a model call is handled here once: time limit, retries with
 * back-off, circuit breaker and finally the rule-based fallback. Callers always get a result.
 */
@Slf4j
@Service
public class AiExecutionService {

    private final AiProviderFactory providers;
    private final TimeLimiter timeLimiter;
    private final AppProperties.Ai config;
    private final CircuitBreaker circuit;

    public AiExecutionService(AiProviderFactory providers, TimeLimiter timeLimiter, AppProperties properties, Clock clock) {
        this.providers = providers;
        this.timeLimiter = timeLimiter;
        this.config = properties.ai();
        this.circuit = new CircuitBreaker(config.circuitFailureThreshold(), config.circuitCooldown(), clock);
    }

    public boolean isCircuitOpen() {
        return circuit.isOpen();
    }

    public <T> AiOutcome<T> execute(String operation, Function<AiProvider, T> call) {
        long started = System.nanoTime();
        AiProvider primary = providers.primary();
        if (!providers.usesModel()) {
            return new AiOutcome<>(call.apply(primary), primary.name(), primary.model(), 1, elapsed(started), false, null);
        }
        String error = "The AI service is temporarily paused after repeated failures";
        int attempt = 0;
        while (attempt < config.maxAttempts() && circuit.tryAcquire()) {
            attempt++;
            try {
                T value = timeLimiter.call(() -> call.apply(primary), config.timeout());
                circuit.recordSuccess();
                log.info("AI {} succeeded: provider={} model={} attempt={} latencyMs={}", operation, primary.name(),
                        primary.model(), attempt, elapsed(started));
                return new AiOutcome<>(value, primary.name(), primary.model(), attempt, elapsed(started), false, null);
            } catch (AiResponseException e) {
                // The service is healthy, its answer was not: worth another try, no reason to trip the breaker.
                circuit.recordSuccess();
                error = "Invalid model output: " + e.getMessage();
            } catch (TimeoutException e) {
                circuit.recordFailure();
                error = "No response within " + config.timeout().toSeconds() + " seconds";
                log.warn("AI {} attempt {} timed out", operation, attempt);
                break; // a second full wait would only keep the user waiting
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                error = "Interrupted";
                break;
            } catch (RuntimeException e) {
                circuit.recordFailure();
                error = "AI service error: " + e.getClass().getSimpleName();
                log.debug("AI call failed", e);
            }
            log.warn("AI {} attempt {} failed: {}", operation, attempt, error);
            if (attempt < config.maxAttempts() && !backOff(attempt)) {
                break;
            }
        }
        AiProvider fallback = providers.fallback();
        T value = call.apply(fallback);
        log.info("AI {} answered by fallback: reason='{}' latencyMs={}", operation, error, elapsed(started));
        return new AiOutcome<>(value, fallback.name(), fallback.model(), attempt, elapsed(started), true, error);
    }

    private boolean backOff(int attempt) {
        try {
            Thread.sleep(config.retryBackoff().toMillis() << (attempt - 1));
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static long elapsed(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }
}
