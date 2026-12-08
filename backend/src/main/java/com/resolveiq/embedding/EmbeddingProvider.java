package com.resolveiq.embedding;

import java.util.List;

/** Maps texts to unit-comparable vectors of {@link #DIMENSIONS} dimensions. */
public interface EmbeddingProvider {

    int DIMENSIONS = 768;

    enum Purpose {
        DOCUMENT, QUERY
    }

    String model();

    List<float[]> embed(List<String> texts, Purpose purpose);
}
