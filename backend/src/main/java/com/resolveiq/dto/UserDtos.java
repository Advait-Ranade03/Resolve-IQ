package com.resolveiq.dto;

import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SupportTeam;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class UserDtos {

    private UserDtos() {
    }

    public record UserResponse(UUID id, String fullName, String email, String jobTitle, RoleName role,
                               SupportTeam supportTeam, DepartmentDtos.DepartmentRef department, boolean active,
                               Instant lastLoginAt, Instant createdAt) {
    }

    /** Minimal reference used inside tickets and comments; never exposes contact details. */
    public record UserRef(UUID id, String fullName, String jobTitle) {
    }

    public record EngineerResponse(UUID id, String fullName, SupportTeam supportTeam, long activeTickets) {
    }

    public record CreateUserRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Email @Size(max = 255) String email,
            @NotNull @Pattern(regexp = AuthDtos.PASSWORD_PATTERN, message = AuthDtos.PASSWORD_MESSAGE) String password,
            @Size(max = 120) String jobTitle,
            @NotNull RoleName role,
            SupportTeam supportTeam,
            UUID departmentId) {
    }

    public record UpdateUserRequest(
            @NotBlank @Size(max = 120) String fullName,
            @Size(max = 120) String jobTitle,
            @NotNull RoleName role,
            SupportTeam supportTeam,
            UUID departmentId,
            @NotNull Boolean active) {
    }

    public record UpdateProfileRequest(@NotBlank @Size(max = 120) String fullName, @Size(max = 120) String jobTitle) {
    }
}
