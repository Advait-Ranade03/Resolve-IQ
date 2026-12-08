package com.resolveiq.rag;

import com.resolveiq.embedding.EmbeddingProvider.Purpose;
import com.resolveiq.embedding.EmbeddingService;
import com.resolveiq.embedding.VectorRepository;
import com.resolveiq.enums.DocumentStatus;
import com.resolveiq.rag.TextChunker.Chunk;
import com.resolveiq.repository.KnowledgeDocumentRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Chunk, embed, store. Old chunks stay searchable until the new ones replace them atomically. */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeIndexingService {

    private static final int EMBEDDING_BATCH = 32;

    private final KnowledgeDocumentRepository documents;
    private final TextChunker chunker;
    private final EmbeddingService embeddings;
    private final VectorRepository vectors;
    private final TransactionTemplate transaction;

    public record IndexingRequested(UUID documentId) {
    }

    private record Source(String title, String content) {
    }

    public void index(UUID documentId) {
        Integer claimed = transaction.execute(tx -> documents.claim(documentId, Instant.now()));
        if (claimed == null || claimed == 0) {
            return;
        }
        try {
            Source source = documents.findById(documentId).map(d -> new Source(d.getTitle(), d.getContent())).orElseThrow();
            List<Chunk> chunks = chunker.split(source.content(), source.title());
            // Title and heading give a short passage the context it needs to be found.
            List<String> texts = chunks.stream()
                    .map(c -> source.title() + "\n" + c.heading() + "\n" + c.content()).toList();
            List<float[]> lexical = texts.stream().map(embeddings::lexical).toList();
            Optional<List<float[]>> semantic = semantic(texts);

            transaction.executeWithoutResult(tx -> documents.findById(documentId).ifPresent(d -> {
                vectors.replaceChunks(documentId, chunks, lexical, semantic, embeddings.semanticModel());
                d.setStatus(DocumentStatus.INDEXED);
                d.setChunkCount(chunks.size());
                d.setIndexedAt(Instant.now());
                d.setErrorMessage(null);
            }));
            log.info("Indexed document {}: chunks={} semantic={}", documentId, chunks.size(), semantic.isPresent());
        } catch (RuntimeException e) {
            log.error("Indexing document {} failed", documentId, e);
            transaction.executeWithoutResult(tx -> documents.findById(documentId).ifPresent(d -> {
                d.setStatus(DocumentStatus.FAILED);
                d.setErrorMessage("Indexing failed. Try again or check the server log.");
            }));
        }
    }

    /** All or nothing: a half-embedded document would be searchable only in part. */
    private Optional<List<float[]>> semantic(List<String> texts) {
        List<float[]> all = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += EMBEDDING_BATCH) {
            var batch = embeddings.semantic(texts.subList(i, Math.min(texts.size(), i + EMBEDDING_BATCH)), Purpose.DOCUMENT);
            if (batch.isEmpty()) {
                return Optional.empty();
            }
            all.addAll(batch.get());
        }
        return all.isEmpty() ? Optional.empty() : Optional.of(all);
    }
}
