package com.resolveiq.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class DepartmentDtos {

    private DepartmentDtos() {
    }

    public record DepartmentRef(UUID id, String name) {
    }

    public record DepartmentResponse(UUID id, String name, String description, boolean active,
                                     long userCount, long openTicketCount) {
    }

    public record DepartmentRequest(@NotBlank @Size(max = 120) String name, @Size(max = 500) String description,
                                    @NotNull Boolean active) {
    }
}
