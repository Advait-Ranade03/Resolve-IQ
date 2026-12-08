package com.resolveiq.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Stops calling a service that keeps failing. After {@code threshold} consecutive failures callers are
 * refused for the cool-down, after which a single trial call decides whether to resume. The state spans
 * several fields, so access is synchronised; nothing slow ever happens while holding the lock.
 */
public class CircuitBreaker {

    private final int threshold;
    private final Duration cooldown;
    private final Clock clock;
    private int failures;
    private Instant openUntil;

    public CircuitBreaker(int threshold, Duration cooldown, Clock clock) {
        this.threshold = threshold;
        this.cooldown = cooldown;
        this.clock = clock;
    }

    public synchronized boolean tryAcquire() {
        if (openUntil == null) {
            return true;
        }
        Instant now = clock.instant();
        if (now.isBefore(openUntil)) {
            return false;
        }
        // Let this caller through as the trial and keep everyone else out for another period.
        openUntil = now.plus(cooldown);
        return true;
    }

    public synchronized void recordSuccess() {
        failures = 0;
        openUntil = null;
    }

    public synchronized void recordFailure() {
        failures++;
        if (failures >= threshold) {
            openUntil = clock.instant().plus(cooldown);
        }
    }

    public synchronized boolean isOpen() {
        return openUntil != null && clock.instant().isBefore(openUntil);
    }
}
