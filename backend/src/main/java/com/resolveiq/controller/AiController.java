package com.resolveiq.controller;

import com.resolveiq.ai.AiStatusService;
import com.resolveiq.dto.AiDtos.AiStatusResponse;
import com.resolveiq.dto.AiDtos.AnalysisItem;
import com.resolveiq.dto.AiDtos.DecisionRequest;
import com.resolveiq.dto.AiDtos.RecommendationResponse;
import com.resolveiq.dto.ApiResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.CurrentUser;
import com.resolveiq.service.RecommendationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "AI recommendations")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AiController {

    private static final String STAFF = "hasAnyRole('ADMIN', 'SUPPORT_ENGINEER')";

    private final RecommendationService recommendationService;
    private final AiStatusService statusService;

    @GetMapping("/ai/status")
    public ApiResponse<AiStatusResponse> status() {
        return ApiResponse.ok(statusService.status());
    }

    @GetMapping("/ai/analyses")
    @PreAuthorize(STAFF)
    public ApiResponse<PageResponse<AnalysisItem>> analyses(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "15") @Min(1) @Max(PageRequests.MAX_SIZE) int size) {
        return ApiResponse.ok(recommendationService.triageOverview(page, size));
    }

    @GetMapping("/tickets/{ticketId}/recommendations")
    @PreAuthorize(STAFF)
    public ApiResponse<List<RecommendationResponse>> forTicket(@PathVariable UUID ticketId, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(recommendationService.forTicket(ticketId, user));
    }

    @PostMapping("/tickets/{ticketId}/recommendations")
    @PreAuthorize(STAFF)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<RecommendationResponse> request(@PathVariable UUID ticketId, @RequestParam RecommendationType type,
                                                       @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(recommendationService.request(ticketId, type, user));
    }

    @PostMapping("/recommendations/{id}/decision")
    @PreAuthorize(STAFF)
    public ApiResponse<RecommendationResponse> decide(@PathVariable UUID id, @Valid @RequestBody DecisionRequest request,
                                                      @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(recommendationService.decide(id, request, user));
    }
}
