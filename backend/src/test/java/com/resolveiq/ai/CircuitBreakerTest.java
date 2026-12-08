package com.resolveiq.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.resolveiq.TestData;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class CircuitBreakerTest {

    @Test
    void letsASingleTrialThroughAfterTheCoolDown() {
        Clock clock = mock();
        when(clock.instant()).thenReturn(TestData.NOW);
        CircuitBreaker breaker = new CircuitBreaker(2, Duration.ofSeconds(30), clock);
        breaker.recordFailure();
        assertThat(breaker.tryAcquire()).isTrue();
        breaker.recordFailure();
        assertThat(breaker.tryAcquire()).isFalse();

        when(clock.instant()).thenReturn(TestData.NOW.plusSeconds(31));
        assertThat(breaker.tryAcquire()).isTrue();
        assertThat(breaker.tryAcquire()).isFalse();
        breaker.recordSuccess();
        assertThat(breaker.tryAcquire()).isTrue();
        assertThat(breaker.isOpen()).isFalse();
    }
}
