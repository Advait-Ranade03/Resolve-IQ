package com.resolveiq.embedding;

import com.resolveiq.enums.SearchMode;

/** A vector together with the space it lives in. {@code model} is null for the lexical space. */
public record QueryVector(SearchMode mode, float[] values, String model) {
}
