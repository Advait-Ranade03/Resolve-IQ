package com.resolveiq.controller;

import com.resolveiq.audit.AuditService;
import com.resolveiq.dto.ApiResponse;
import com.resolveiq.dto.ConfigDtos.AuditLogResponse;
import com.resolveiq.dto.ConfigDtos.CategoryRequest;
import com.resolveiq.dto.ConfigDtos.CategoryResponse;
import com.resolveiq.dto.ConfigDtos.SettingRequest;
import com.resolveiq.dto.ConfigDtos.SettingResponse;
import com.resolveiq.dto.ConfigDtos.SlaPolicyRequest;
import com.resolveiq.dto.ConfigDtos.SlaPolicyResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.CurrentUser;
import com.resolveiq.service.CategoryService;
import com.resolveiq.service.SettingsService;
import com.resolveiq.service.SlaService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Configuration")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ConfigController {

    private final CategoryService categoryService;
    private final SlaService slaService;
    private final SettingsService settingsService;
    private final AuditService auditService;

    @GetMapping("/categories")
    public ApiResponse<List<CategoryResponse>> categories() {
        return ApiResponse.ok(categoryService.list());
    }

    @PutMapping("/categories/{code}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<CategoryResponse>> updateCategory(@PathVariable TicketCategory code,
                                                              @Valid @RequestBody CategoryRequest request,
                                                              @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(categoryService.update(code, request, user));
    }

    @GetMapping("/sla-policies")
    public ApiResponse<List<SlaPolicyResponse>> slaPolicies() {
        return ApiResponse.ok(slaService.listPolicies());
    }

    @PutMapping("/sla-policies/{priority}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<SlaPolicyResponse>> updateSlaPolicy(@PathVariable TicketPriority priority,
                                                                @Valid @RequestBody SlaPolicyRequest request,
                                                                @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(slaService.updatePolicy(priority, request, user));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<SettingResponse>> settings() {
        return ApiResponse.ok(settingsService.list());
    }

    @PutMapping("/settings/{key}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<SettingResponse>> updateSetting(@PathVariable String key,
                                                            @Valid @RequestBody SettingRequest request,
                                                            @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(settingsService.update(key, request.value(), user));
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<PageResponse<AuditLogResponse>> auditLogs(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageRequests.MAX_SIZE) int size) {
        return ApiResponse.ok(auditService.list(page, size));
    }
}
