package com.resolveiq.rag;

import com.resolveiq.config.AppProperties;
import com.resolveiq.embedding.EmbeddingProvider.Purpose;
import com.resolveiq.embedding.QueryVector;
import com.resolveiq.embedding.QueryVectorService;
import com.resolveiq.embedding.VectorRepository;
import com.resolveiq.enums.DocumentAudience;
import com.resolveiq.enums.SearchMode;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.service.SettingsService;
import com.resolveiq.service.SettingsService.Setting;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** The retrieval half of RAG. Audience is enforced in SQL, before ranking, not by the model. */
@Service
@RequiredArgsConstructor
public class KnowledgeSearchService {

    private static final int EXCERPT_LENGTH = 320;

    private final QueryVectorService queryVectors;
    private final VectorRepository vectors;
    private final SettingsService settings;
    private final AppProperties properties;

    public record SearchResult(SearchMode mode, List<RetrievedChunk> chunks) {

        public Double topScore() {
            return chunks.isEmpty() ? null : chunks.getFirst().score();
        }

        /** Citations for the given 1-based positions, keeping the numbers used in the answer text. */
        public List<SourceReference> references(List<Integer> numbers) {
            return numbers.stream().map(n -> {
                RetrievedChunk c = chunks.get(n - 1);
                String excerpt = c.content().length() <= EXCERPT_LENGTH ? c.content()
                        : c.content().substring(0, EXCERPT_LENGTH) + "...";
                return new SourceReference(n, c.documentId(), c.documentTitle(), c.heading(), excerpt, c.score());
            }).toList();
        }

        public List<SourceReference> allReferences() {
            return references(IntStream.rangeClosed(1, chunks.size()).boxed().toList());
        }
    }

    public SearchResult search(String query, TicketCategory category, AuthenticatedUser user) {
        return search(query, category, user.isStaff() ? null : DocumentAudience.EVERYONE);
    }

    /** For the resolution assistant, whose output only support staff can read. */
    public SearchResult searchAsStaff(String query) {
        return search(query, null, (DocumentAudience) null);
    }

    private SearchResult search(String query, TicketCategory category, DocumentAudience audience) {
        QueryVector vector = queryVectors.forText(query, Purpose.QUERY, VectorRepository.Table.CHUNKS);
        double threshold = settings.get(vector.mode() == SearchMode.SEMANTIC
                ? Setting.RAG_SEMANTIC_THRESHOLD : Setting.RAG_LEXICAL_THRESHOLD);
        return new SearchResult(vector.mode(),
                vectors.searchChunks(vector, audience, category, threshold, properties.rag().topK()));
    }
}
