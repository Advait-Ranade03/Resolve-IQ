package com.resolveiq.notification;

import com.resolveiq.config.AppProperties;
import com.resolveiq.dto.NotificationDtos.NotificationResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.entity.Ticket;
import com.resolveiq.entity.User;
import com.resolveiq.enums.EmailStatus;
import com.resolveiq.enums.NotificationType;
import com.resolveiq.enums.RoleName;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.repository.NotificationRepository;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.service.event.TicketEvent;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Decides who hears about an event and stores one notification per person and event. */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notifications;
    private final TicketRepository tickets;
    private final UserRepository users;
    private final AppProperties properties;
    private final Clock clock;

    private record Draft(NotificationType type, String title, String message, Set<User> recipients) {
    }

    /** Idempotent. Returns the number of notifications actually created. */
    @Transactional
    public int process(TicketEvent event) {
        Ticket ticket = tickets.findWithDetailsById(event.ticketId()).orElse(null);
        if (ticket == null) {
            return 0;
        }
        Draft draft = draft(event, ticket);
        EmailStatus email = properties.mail().enabled() ? EmailStatus.PENDING : EmailStatus.SKIPPED;
        int created = 0;
        for (User recipient : draft.recipients()) {
            if (recipient.isActive()) {
                created += notifications.insertIfAbsent(recipient.getId(), ticket.getId(), draft.type().name(),
                        draft.title(), draft.message(), event.key(), email.name(), clock.instant());
            }
        }
        return created;
    }

    private Draft draft(TicketEvent event, Ticket t) {
        String ref = t.reference();
        // The compiler rejects this switch if an event type is added and not handled.
        return switch (event) {
            case TicketEvent.Created e -> new Draft(NotificationType.TICKET_CREATED, ref + " was submitted",
                    "New %s ticket: %s".formatted(t.getPriority().name().toLowerCase(), t.getTitle()), triageTeam(t));
            case TicketEvent.Assigned e -> new Draft(NotificationType.TICKET_ASSIGNED, ref + " was assigned",
                    "%s is now working on: %s".formatted(
                            t.getAssignee() == null ? "An engineer" : t.getAssignee().getFullName(), t.getTitle()),
                    participantsExcept(t, e.actorId()));
            case TicketEvent.StatusChanged e -> new Draft(NotificationType.STATUS_CHANGED,
                    "%s is now %s".formatted(ref, e.to().name().toLowerCase().replace('_', ' ')), t.getTitle(),
                    // The assignment alert already covers this step.
                    e.to() == com.resolveiq.enums.TicketStatus.ASSIGNED ? Set.of() : participantsExcept(t, e.actorId()));
            case TicketEvent.Commented e -> {
                Set<User> recipients = participantsExcept(t, e.actorId());
                if (e.internal()) {
                    recipients.remove(t.getRequester());
                }
                yield new Draft(NotificationType.NEW_COMMENT,
                        (e.internal() ? "New internal note on " : "New reply on ") + ref, t.getTitle(), recipients);
            }
            case TicketEvent.SlaWarning e -> new Draft(NotificationType.SLA_WARNING,
                    "%s is close to its %s target".formatted(ref, e.target().name().toLowerCase()), t.getTitle(),
                    t.getAssignee() != null ? Set.of(t.getAssignee()) : admins());
            case TicketEvent.SlaBreached e -> {
                Set<User> recipients = admins();
                if (t.getAssignee() != null) {
                    recipients.add(t.getAssignee());
                }
                yield new Draft(NotificationType.SLA_ESCALATION,
                        "%s missed its %s target".formatted(ref, e.target().name().toLowerCase()),
                        "Escalated to level %d: %s".formatted(t.getEscalationLevel(), t.getTitle()), recipients);
            }
        };
    }

    private Set<User> participantsExcept(Ticket t, UUID actorId) {
        Set<User> people = new HashSet<>();
        people.add(t.getRequester());
        if (t.getAssignee() != null) {
            people.add(t.getAssignee());
        }
        people.removeIf(u -> u.getId().equals(actorId));
        return people;
    }

    /** Engineers on the responsible team, or all engineers when that team has nobody. */
    private Set<User> triageTeam(Ticket t) {
        List<User> team = t.getSupportTeam() == null ? List.of() : users.findActiveEngineersByTeam(t.getSupportTeam());
        return new HashSet<>(team.isEmpty() ? users.findActiveByRole(RoleName.SUPPORT_ENGINEER) : team);
    }

    private Set<User> admins() {
        return new HashSet<>(users.findActiveByRole(RoleName.ADMIN));
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(AuthenticatedUser user, boolean unreadOnly, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size);
        var result = unreadOnly
                ? notifications.findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(user.id(), pageable)
                : notifications.findByUserIdOrderByCreatedAtDesc(user.id(), pageable);
        return PageResponse.of(result, n -> new NotificationResponse(n.getId(), n.getType(), n.getTitle(),
                n.getMessage(), n.getTicketId(), n.getReadAt() != null, n.getCreatedAt()));
    }

    @Transactional(readOnly = true)
    public long unreadCount(AuthenticatedUser user) {
        return notifications.countByUserIdAndReadAtIsNull(user.id());
    }

    @Transactional
    public void markRead(UUID id, AuthenticatedUser user) {
        if (notifications.markRead(id, user.id(), clock.instant()) == 0
                && notifications.findById(id).filter(n -> n.getUser().getId().equals(user.id())).isEmpty()) {
            throw ResourceNotFoundException.of("Notification", id);
        }
    }

    @Transactional
    public void markAllRead(AuthenticatedUser user) {
        notifications.markAllRead(user.id(), clock.instant());
    }
}
