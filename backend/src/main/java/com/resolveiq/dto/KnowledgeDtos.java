package com.resolveiq.dto;

import com.resolveiq.enums.DocumentAudience;
import com.resolveiq.enums.DocumentStatus;
import com.resolveiq.enums.FileType;
import com.resolveiq.enums.SearchMode;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.rag.SourceReference;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class KnowledgeDtos {

    private KnowledgeDtos() {
    }

    public record DocumentResponse(UUID id, String title, String fileName, FileType fileType, TicketCategory category,
                                   DocumentAudience audience, DocumentStatus status, int chunkCount, long sizeBytes,
                                   String errorMessage, Instant indexedAt, Instant createdAt) {
    }

    public record DocumentDetail(DocumentResponse document, String content) {
    }

    public record AskRequest(@NotBlank @Size(min = 3, max = 2000) String question, TicketCategory category) {
    }

    public record AnswerResponse(UUID id, String question, String answer, boolean grounded, Double topScore,
                                 List<SourceReference> sources, String provider, SearchMode searchMode, long latencyMs,
                                 Instant createdAt) {
    }

    public record SearchResponse(SearchMode searchMode, List<SourceReference> results) {
    }
}
