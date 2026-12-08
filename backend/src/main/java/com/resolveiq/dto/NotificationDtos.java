package com.resolveiq.dto;

import com.resolveiq.enums.NotificationType;
import java.time.Instant;
import java.util.UUID;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationResponse(UUID id, NotificationType type, String title, String message, UUID ticketId,
                                       boolean read, Instant createdAt) {
    }
}
