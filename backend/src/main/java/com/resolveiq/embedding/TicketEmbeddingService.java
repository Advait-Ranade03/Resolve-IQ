package com.resolveiq.embedding;

import com.resolveiq.embedding.EmbeddingProvider.Purpose;
import com.resolveiq.repository.TicketRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** Keeps stored vectors in step with ticket text and the configured model. */
@Slf4j
@Service
@RequiredArgsConstructor
public class TicketEmbeddingService {

    private static final int BATCH = 32;

    private final TicketRepository tickets;
    private final EmbeddingService embeddings;
    private final VectorRepository vectors;

    public static String text(String title, String description) {
        return title + "\n" + description;
    }

    public void refresh(UUID ticketId) {
        tickets.findById(ticketId).ifPresent(t -> {
            String text = text(t.getTitle(), t.getDescription());
            vectors.saveTicket(ticketId, embeddings.lexical(text), embeddings.semantic(text, Purpose.DOCUMENT),
                    embeddings.semanticModel());
        });
    }

    /**
     * Catches up on tickets created while the model was offline, and re-embeds everything after the
     * model name changes. One batch per run keeps the load on a local model low.
     */
    public void backfill() {
        for (var pending : vectors.findTicketsWithoutEmbedding(BATCH)) {
            vectors.saveTicket(pending.id(), embeddings.lexical(pending.text()), java.util.Optional.empty(), null);
        }
        if (!embeddings.isSemanticEnabled()) {
            return;
        }
        String model = embeddings.semanticModel();
        List<VectorRepository.Pending> batch = vectors.findTicketsWithoutSemantic(model, BATCH);
        embeddings.semantic(batch.stream().map(VectorRepository.Pending::text).toList(), Purpose.DOCUMENT)
                .ifPresent(result -> {
                    for (int i = 0; i < batch.size(); i++) {
                        var item = batch.get(i);
                        vectors.saveTicket(item.id(), embeddings.lexical(item.text()),
                                java.util.Optional.of(result.get(i)), model);
                    }
                    log.info("Backfilled semantic embeddings for {} tickets", batch.size());
                });
        List<VectorRepository.Pending> chunks = vectors.findChunksWithoutSemantic(model, BATCH);
        embeddings.semantic(chunks.stream().map(VectorRepository.Pending::text).toList(), Purpose.DOCUMENT)
                .ifPresent(result -> {
                    for (int i = 0; i < chunks.size(); i++) {
                        vectors.updateChunkSemantic(chunks.get(i).id(), result.get(i), model);
                    }
                    log.info("Backfilled semantic embeddings for {} knowledge chunks", chunks.size());
                });
    }
}
