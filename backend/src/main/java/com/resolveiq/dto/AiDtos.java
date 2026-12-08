package com.resolveiq.dto;

import com.resolveiq.enums.RecommendationDecision;
import com.resolveiq.enums.RecommendationStatus;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.enums.SearchMode;
import com.resolveiq.enums.Severity;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.rag.SourceReference;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

public final class AiDtos {

    private AiDtos() {
    }

    public record AiStatusResponse(String provider, String chatModel, String embeddingModel, boolean chatAvailable,
                                   boolean embeddingAvailable, String message, Instant checkedAt) {
    }

    @Builder
    public record RecommendationResponse(UUID id, RecommendationType type, RecommendationStatus status,
                                         RecommendationDecision decision, TicketCategory category,
                                         TicketPriority priority, Severity severity, SupportTeam supportTeam,
                                         String summary, String recommendedResolution, String reasoning,
                                         List<String> keywords, List<String> possibleCauses,
                                         List<String> troubleshootingSteps, List<SourceReference> sources,
                                         Double confidence, String provider, String model, Integer attempts,
                                         Long latencyMs, String errorMessage, Instant createdAt,
                                         List<FeedbackResponse> feedback) {
    }

    public record FeedbackResponse(String userName, RecommendationDecision decision, String editedContent,
                                   String comment, Instant createdAt) {
    }

    /** One row of the AI analysis page: what the model said next to what the ticket says now. */
    public record AnalysisItem(TicketDtos.TicketRef ticket, TicketStatus ticketStatus, TicketCategory currentCategory,
                               TicketPriority currentPriority, RecommendationResponse recommendation) {
    }

    /**
     * Category, priority and team are used when a TRIAGE suggestion is EDITED; editedResolution when a
     * RESOLUTION suggestion is EDITED.
     */
    public record DecisionRequest(@NotNull RecommendationDecision decision, TicketCategory category,
                                  TicketPriority priority, SupportTeam supportTeam,
                                  @Size(max = 10000) String editedResolution, @Size(max = 1000) String comment) {
    }

    public record DuplicateCheckRequest(@NotBlank @Size(max = 200) String title,
                                        @NotBlank @Size(max = 10000) String description) {
    }

    /** For another employee's ticket only non-personal facts are filled in and {@code ticketId} is null. */
    public record DuplicateCandidate(UUID ticketId, String reference, String title, TicketStatus status,
                                     TicketPriority priority, TicketCategory category, double similarity,
                                     Instant createdAt) {
    }

    public record DuplicateResponse(SearchMode searchMode, double threshold, List<DuplicateCandidate> candidates) {
    }

    public record DuplicatePair(DuplicateCandidate first, DuplicateCandidate second, double similarity, boolean linked) {
    }

    public record DuplicatePairsResponse(SearchMode searchMode, double threshold, List<DuplicatePair> pairs) {
    }
}
