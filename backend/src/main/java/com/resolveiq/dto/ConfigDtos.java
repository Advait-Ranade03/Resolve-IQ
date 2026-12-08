package com.resolveiq.dto;

import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class ConfigDtos {

    private ConfigDtos() {
    }

    public record CategoryResponse(TicketCategory code, String displayName, String description,
                                   SupportTeam defaultTeam, boolean active) {
    }

    public record CategoryRequest(@NotBlank @Size(max = 80) String displayName, @Size(max = 300) String description,
                                  @NotNull SupportTeam defaultTeam, @NotNull Boolean active) {
    }

    public record SlaPolicyResponse(TicketPriority priority, int responseMinutes, int resolutionMinutes) {
    }

    public record SlaPolicyRequest(@Min(1) @Max(525600) int responseMinutes,
                                   @Min(1) @Max(525600) int resolutionMinutes) {
        @AssertTrue(message = "Resolution target cannot be shorter than the response target")
        public boolean isResolutionMinutesValid() {
            return resolutionMinutes >= responseMinutes;
        }
    }

    public record SettingResponse(String key, String value, String defaultValue, double min, double max) {
    }

    public record SettingRequest(@NotBlank String value) {
    }

    public record AuditLogResponse(UUID id, String actorEmail, String action, String entityType, String entityId,
                                   String details, Instant createdAt) {
    }
}
