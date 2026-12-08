package com.resolveiq.ai;

/** A result plus how it was obtained, so quality and latency can be tracked per provider. */
public record AiOutcome<T>(T value, String provider, String model, int attempts, long latencyMs,
                           boolean fallback, String error) {
}
