package com.resolveiq.embedding;

import com.resolveiq.ai.AiResponseException;
import java.util.List;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class OllamaEmbeddingProvider implements EmbeddingProvider {

    private final EmbeddingModel embeddingModel;
    private final String model;

    public OllamaEmbeddingProvider(EmbeddingModel embeddingModel,
                                   @Value("${spring.ai.ollama.embedding.options.model}") String model) {
        this.embeddingModel = embeddingModel;
        this.model = model;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public List<float[]> embed(List<String> texts, Purpose purpose) {
        List<float[]> vectors = embeddingModel.embed(texts.stream().map(t -> prefix(purpose) + t).toList());
        if (vectors.size() != texts.size() || vectors.stream().anyMatch(v -> v.length != DIMENSIONS)) {
            throw new AiResponseException("Embedding model '%s' must return %d dimensions, as the vector columns do"
                    .formatted(model, DIMENSIONS));
        }
        return vectors;
    }

    /** nomic-embed-text was trained with task prefixes and loses accuracy without them. */
    private String prefix(Purpose purpose) {
        if (!model.startsWith("nomic-embed-text")) {
            return "";
        }
        return purpose == Purpose.QUERY ? "search_query: " : "search_document: ";
    }
}
