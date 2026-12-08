package com.resolveiq.mapper;

import com.resolveiq.dto.TicketDtos.AttachmentResponse;
import com.resolveiq.dto.TicketDtos.CommentResponse;
import com.resolveiq.dto.TicketDtos.HistoryResponse;
import com.resolveiq.dto.TicketDtos.Permissions;
import com.resolveiq.dto.TicketDtos.SlaInfo;
import com.resolveiq.dto.TicketDtos.TicketDetail;
import com.resolveiq.dto.TicketDtos.TicketRef;
import com.resolveiq.dto.TicketDtos.TicketSummary;
import com.resolveiq.entity.Ticket;
import com.resolveiq.entity.TicketAttachment;
import com.resolveiq.entity.TicketComment;
import com.resolveiq.entity.TicketHistory;
import com.resolveiq.enums.RoleName;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.TicketAccessPolicy;
import com.resolveiq.service.SlaService;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import com.resolveiq.enums.TicketStatus;

@Component
@RequiredArgsConstructor
public class TicketMapper {

    private final UserMapper users;
    private final TicketAccessPolicy access;
    private final SlaService slaService;

    public TicketSummary toSummary(Ticket t) {
        return TicketSummary.builder()
                .id(t.getId()).reference(t.reference()).title(t.getTitle())
                .status(t.getStatus()).priority(t.getPriority()).category(t.getCategory())
                .supportTeam(t.getSupportTeam())
                .requester(users.toRef(t.getRequester())).assignee(users.toRef(t.getAssignee()))
                .department(users.toRef(t.getDepartment()))
                .createdAt(t.getCreatedAt()).updatedAt(t.getUpdatedAt())
                .sla(new SlaInfo(slaService.stateOf(t), t.getResponseDueAt(), t.getResolutionDueAt(),
                        t.getFirstRespondedAt(), t.isResponseBreached(), t.isResolutionBreached(),
                        t.getEscalationLevel()))
                .build();
    }

    public TicketDetail toDetail(Ticket t, AuthenticatedUser user) {
        Ticket original = t.getDuplicateOf();
        // Draft resolution notes stay internal until an engineer actually resolves the ticket.
        boolean showResolution = user.isStaff() || t.getStatus().isFinished();
        boolean showOriginal = original != null && access.canView(user, original);
        return TicketDetail.builder()
                .ticket(toSummary(t))
                .description(t.getDescription())
                .resolutionNotes(showResolution ? t.getResolutionNotes() : null)
                .resolvedAt(t.getResolvedAt()).closedAt(t.getClosedAt())
                .duplicateOf(showOriginal ? new TicketRef(original.getId(), original.reference(), original.getTitle()) : null)
                .version(t.getVersion())
                .permissions(permissions(t, user))
                .build();
    }

    private Permissions permissions(Ticket t, AuthenticatedUser user) {
        boolean open = !t.getStatus().isFinished();
        boolean mayAssignNow = open && t.getStatus() != TicketStatus.WAITING_FOR_USER;
        return new Permissions(access.canEdit(user, t), open && access.canTriage(user, t), access.canWork(user, t),
                mayAssignNow && user.isAdmin(),
                mayAssignNow && user.roles().contains(RoleName.SUPPORT_ENGINEER) && t.getAssignee() == null,
                user.isStaff(),
                Arrays.stream(TicketStatus.values()).filter(s -> access.canTransition(user, t, s)).toList());
    }

    public CommentResponse toResponse(TicketComment c) {
        boolean support = !c.getAuthor().roleNames().equals(java.util.Set.of(RoleName.EMPLOYEE));
        return new CommentResponse(c.getId(), users.toRef(c.getAuthor()), support, c.getBody(), c.isInternal(),
                c.getCreatedAt());
    }

    public AttachmentResponse toResponse(TicketAttachment a) {
        return new AttachmentResponse(a.getId(), a.getOriginalName(), a.getContentType(), a.getSizeBytes(),
                users.toRef(a.getUploadedBy()), a.getCreatedAt());
    }

    public HistoryResponse toResponse(TicketHistory h) {
        return new HistoryResponse(h.getId(), h.getAction(), h.getActor() == null ? "System" : h.getActor().getFullName(),
                h.getOldValue(), h.getNewValue(), h.getCreatedAt());
    }
}
