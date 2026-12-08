package com.resolveiq.dto;

import com.resolveiq.enums.HistoryAction;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.enums.TicketStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

public final class TicketDtos {

    private TicketDtos() {
    }

    public enum Scope {
        ALL, ASSIGNED_TO_ME, UNASSIGNED, REQUESTED_BY_ME
    }

    /** Query-string filters for the ticket list. Every field is optional. */
    public record TicketFilter(@Size(max = 200) String q, List<TicketStatus> status, List<TicketPriority> priority,
                               List<TicketCategory> category, UUID departmentId, Scope scope, Boolean overdue) {
    }

    public record CreateTicketRequest(
            @NotBlank @Size(min = 5, max = 200) String title,
            @NotBlank @Size(min = 10, max = 10000) String description,
            TicketCategory category,
            TicketPriority priority) {
    }

    /** {@code version} is the value the client last read; a mismatch means a concurrent edit. */
    public record UpdateTicketRequest(
            @NotBlank @Size(min = 5, max = 200) String title,
            @NotBlank @Size(min = 10, max = 10000) String description,
            @NotNull Long version) {
    }

    public record ClassificationRequest(@NotNull TicketCategory category, @NotNull TicketPriority priority,
                                        @NotNull SupportTeam supportTeam) {
    }

    public record AssignRequest(@NotNull UUID assigneeId) {
    }

    public record StatusRequest(@NotNull TicketStatus status, @Size(max = 10000) String resolutionNotes) {
    }

    public record DuplicateRequest(UUID duplicateOfId) {
    }

    public record CommentRequest(@NotBlank @Size(max = 5000) String body, boolean internal) {
    }

    @Builder
    public record TicketSummary(UUID id, String reference, String title, TicketStatus status, TicketPriority priority,
                                TicketCategory category, SupportTeam supportTeam, UserDtos.UserRef requester,
                                UserDtos.UserRef assignee, DepartmentDtos.DepartmentRef department,
                                Instant createdAt, Instant updatedAt, SlaInfo sla) {
    }

    @Builder
    public record TicketDetail(TicketSummary ticket, String description, String resolutionNotes,
                               Instant resolvedAt, Instant closedAt, TicketRef duplicateOf,
                               long version, Permissions permissions) {
    }

    public record TicketRef(UUID id, String reference, String title) {
    }

    /** What the caller may do right now, so the UI never offers an action the API would refuse. */
    public record Permissions(boolean canEdit, boolean canTriage, boolean canWork, boolean canAssign,
                              boolean canClaim, boolean staff, List<TicketStatus> transitions) {
    }

    public enum SlaState {
        ON_TRACK, AT_RISK, BREACHED, PAUSED, MET
    }

    public record SlaInfo(SlaState state, Instant responseDueAt, Instant resolutionDueAt, Instant firstRespondedAt,
                          boolean responseBreached, boolean resolutionBreached, int escalationLevel) {
    }

    public record CommentResponse(UUID id, UserDtos.UserRef author, boolean fromSupport, String body,
                                  boolean internal, Instant createdAt) {
    }

    public record AttachmentResponse(UUID id, String fileName, String contentType, long sizeBytes,
                                     UserDtos.UserRef uploadedBy, Instant createdAt) {
    }

    public record HistoryResponse(UUID id, HistoryAction action, String actor, String oldValue, String newValue,
                                  Instant createdAt) {
    }
}
