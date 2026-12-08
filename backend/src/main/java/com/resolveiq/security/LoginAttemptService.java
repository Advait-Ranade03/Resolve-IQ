package com.resolveiq.security;

import com.resolveiq.config.AppProperties;
import com.resolveiq.exception.TooManyRequestsException;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Slows down password guessing. Keyed by account and client address together, so an attacker cannot
 * lock a colleague out from elsewhere. State is per instance; a shared store would be needed to
 * enforce one limit across several instances.
 */
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final AppProperties properties;
    private final Clock clock;

    public void assertAllowed(String email, String clientAddress) {
        Attempts current = attempts.get(key(email, clientAddress));
        if (current != null && current.failures() >= properties.security().maxLoginFailures()
                && !isExpired(current)) {
            throw new TooManyRequestsException("Too many failed sign-in attempts. Please try again later.");
        }
    }

    public void recordFailure(String email, String clientAddress) {
        // merge() is atomic per key, so parallel guesses cannot slip past the counter.
        attempts.merge(key(email, clientAddress), new Attempts(1, clock.instant()), (old, fresh) ->
                isExpired(old) ? fresh : new Attempts(old.failures() + 1, fresh.lastFailure()));
    }

    public void recordSuccess(String email, String clientAddress) {
        attempts.remove(key(email, clientAddress));
    }

    @Scheduled(fixedDelayString = "PT10M")
    void evictExpired() {
        attempts.values().removeIf(this::isExpired);
    }

    private boolean isExpired(Attempts a) {
        return a.lastFailure().plus(properties.security().loginLockout()).isBefore(clock.instant());
    }

    private static String key(String email, String clientAddress) {
        return email.toLowerCase() + '|' + clientAddress;
    }

    private record Attempts(int failures, Instant lastFailure) {
    }
}
