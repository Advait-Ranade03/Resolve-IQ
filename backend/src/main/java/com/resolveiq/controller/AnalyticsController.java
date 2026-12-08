package com.resolveiq.controller;

import com.resolveiq.dto.AnalyticsDtos.AnalyticsResponse;
import com.resolveiq.dto.AnalyticsDtos.DashboardResponse;
import com.resolveiq.dto.ApiResponse;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.CurrentUser;
import com.resolveiq.service.AnalyticsService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Analytics")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping("/dashboard")
    public ApiResponse<DashboardResponse> dashboard(@CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(analyticsService.dashboard(user));
    }

    @GetMapping("/analytics/overview")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<AnalyticsResponse> overview(@RequestParam(defaultValue = "30") @Min(7) @Max(365) int days) {
        return ApiResponse.ok(analyticsService.overview(days));
    }
}
