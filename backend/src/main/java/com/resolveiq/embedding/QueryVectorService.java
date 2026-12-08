package com.resolveiq.embedding;

import com.resolveiq.embedding.EmbeddingProvider.Purpose;
import com.resolveiq.embedding.VectorRepository.Table;
import com.resolveiq.enums.SearchMode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Decides which vector space a search uses: semantic when model and index are ready, else lexical. */
@Service
@RequiredArgsConstructor
public class QueryVectorService {

    private final EmbeddingService embeddings;
    private final VectorRepository vectors;

    public QueryVector forText(String text, Purpose purpose, Table table) {
        if (modeFor(table) == SearchMode.SEMANTIC) {
            var semantic = embeddings.semantic(text, purpose);
            if (semantic.isPresent()) {
                return new QueryVector(SearchMode.SEMANTIC, semantic.get(), embeddings.semanticModel());
            }
        }
        return new QueryVector(SearchMode.LEXICAL, embeddings.lexical(text), null);
    }

    public SearchMode modeFor(Table table) {
        return embeddings.isSemanticEnabled() && vectors.isSemanticReady(table, embeddings.semanticModel())
                ? SearchMode.SEMANTIC : SearchMode.LEXICAL;
    }
}
