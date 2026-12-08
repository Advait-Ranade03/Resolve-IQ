package com.resolveiq.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.resolveiq.config.AppProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AiExecutionServiceTest {

    private static final TicketContext TICKET = new TicketContext("VPN drops", "VPN drops on Wi-Fi");

    private final AiProvider model = mock();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final TriageResult good = new RuleBasedAiProvider().triage(TICKET);
    private AiExecutionService service;

    @BeforeEach
    void setUp() {
        AppProperties properties = mock();
        when(properties.ai()).thenReturn(new AppProperties.Ai("model", Duration.ofMillis(200), 2, Duration.ofMillis(1), 1, 3,
                Duration.ofMinutes(1), Duration.ofMinutes(5)));
        when(model.name()).thenReturn("model");
        when(model.model()).thenReturn("test-model");
        AiProviderFactory factory = new AiProviderFactory(List.of(model, new RuleBasedAiProvider()), properties);
        service = new AiExecutionService(factory, new TimeLimiter(executor), properties, Clock.systemUTC());
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    private AiOutcome<TriageResult> triage() {
        return service.execute("test", p -> p.triage(TICKET));
    }

    @Test
    void retriesAfterInvalidOutput() {
        when(model.triage(any())).thenThrow(new AiResponseException("bad")).thenReturn(good);
        AiOutcome<TriageResult> outcome = triage();
        assertThat(outcome.fallback()).isFalse();
        assertThat(outcome.attempts()).isEqualTo(2);
        assertThat(outcome.provider()).isEqualTo("model");
    }

    @Test
    void fallsBackWhenEveryAttemptFails() {
        when(model.triage(any())).thenThrow(new IllegalStateException("connection refused"));
        AiOutcome<TriageResult> outcome = triage();
        assertThat(outcome.fallback()).isTrue();
        assertThat(outcome.provider()).isEqualTo("rule-based");
        assertThat(outcome.value()).isEqualTo(good);
        assertThat(outcome.error()).isNotBlank();
    }

    @Test
    void givesUpOnASlowModel() {
        when(model.triage(any())).thenAnswer(i -> {
            Thread.sleep(10_000);
            return good;
        });
        AiOutcome<TriageResult> outcome = triage();
        assertThat(outcome.fallback()).isTrue();
        assertThat(outcome.latencyMs()).isLessThan(3_000);
    }

    @Test
    void stopsCallingAModelThatKeepsFailing() {
        when(model.triage(any())).thenThrow(new IllegalStateException("down"));
        triage(); // two failures
        triage(); // third failure opens the circuit
        triage(); // not attempted at all
        verify(model, times(3)).triage(any());
        assertThat(service.isCircuitOpen()).isTrue();
    }
}
