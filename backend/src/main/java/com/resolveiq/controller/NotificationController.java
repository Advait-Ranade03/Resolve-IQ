package com.resolveiq.controller;

import com.resolveiq.dto.ApiResponse;
import com.resolveiq.dto.NotificationDtos.NotificationResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.notification.NotificationService;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Notifications")
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    public ApiResponse<PageResponse<NotificationResponse>> list(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageRequests.MAX_SIZE) int size,
            @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(notificationService.list(user, unreadOnly, page, size));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Long> unreadCount(@CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(notificationService.unreadCount(user));
    }

    @PostMapping("/{id}/read")
    public ApiResponse<Void> markRead(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        notificationService.markRead(id, user);
        return ApiResponse.ok(null);
    }

    @PostMapping("/read-all")
    public ApiResponse<Void> markAllRead(@CurrentUser AuthenticatedUser user) {
        notificationService.markAllRead(user);
        return ApiResponse.ok(null);
    }
}
