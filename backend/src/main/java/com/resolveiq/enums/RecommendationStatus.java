package com.resolveiq.enums;

/** FALLBACK means the language model was unavailable and the rule-based engine answered instead. */
public enum RecommendationStatus {
    PENDING, PROCESSING, COMPLETED, FALLBACK, FAILED;

    public boolean isReady() {
        return this == COMPLETED || this == FALLBACK;
    }
}
