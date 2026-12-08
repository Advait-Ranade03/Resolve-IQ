package com.resolveiq.repository;

import com.resolveiq.dto.TicketDtos.Scope;
import com.resolveiq.dto.TicketDtos.TicketFilter;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.security.AuthenticatedUser;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.jpa.domain.Specification;

/** Builds one dynamic, parameterised query from the optional list filters. */
public final class TicketSpecifications {

    private static final Pattern REFERENCE = Pattern.compile("(?i)^(?:inc-?)?(\\d{1,12})$");

    private TicketSpecifications() {
    }

    public static Specification<Ticket> matching(TicketFilter filter, AuthenticatedUser user, Instant now) {
        return (root, query, cb) -> {
            List<Predicate> all = new ArrayList<>();

            // Row-level security: applied first and independent of anything the client sends.
            Scope scope = user.isStaff() ? filter.scope() : Scope.REQUESTED_BY_ME;
            if (scope == Scope.REQUESTED_BY_ME) {
                all.add(cb.equal(root.get("requester").get("id"), user.id()));
            } else if (scope == Scope.ASSIGNED_TO_ME) {
                all.add(cb.equal(root.get("assignee").get("id"), user.id()));
            } else if (scope == Scope.UNASSIGNED) {
                all.add(cb.isNull(root.get("assignee")));
            }

            addIn(all, root.get("status"), filter.status());
            addIn(all, root.get("priority"), filter.priority());
            addIn(all, root.get("category"), filter.category());
            if (filter.departmentId() != null) {
                all.add(cb.equal(root.get("department").get("id"), filter.departmentId()));
            }
            if (Boolean.TRUE.equals(filter.overdue())) {
                all.add(cb.not(root.get("status").in(TicketStatus.FINISHED)));
                all.add(cb.or(
                        cb.and(cb.isNull(root.get("firstRespondedAt")), cb.lessThanOrEqualTo(root.get("responseDueAt"), now)),
                        cb.and(cb.isNull(root.get("waitingSince")), cb.lessThanOrEqualTo(root.get("resolutionDueAt"), now))));
            }
            if (filter.q() != null && !filter.q().isBlank()) {
                String pattern = likePattern(filter.q());
                List<Predicate> text = new ArrayList<>(List.of(
                        cb.like(cb.lower(root.get("title")), pattern, '\\'),
                        cb.like(cb.lower(root.get("description")), pattern, '\\')));
                Matcher reference = REFERENCE.matcher(filter.q().trim());
                if (reference.matches()) {
                    text.add(cb.equal(root.get("ticketNumber"), Long.parseLong(reference.group(1))));
                }
                all.add(cb.or(text.toArray(Predicate[]::new)));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    /** Escapes LIKE wildcards so a search for "100%" means exactly that. */
    public static String likePattern(String text) {
        return "%" + text.trim().toLowerCase()
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static void addIn(List<Predicate> target, jakarta.persistence.criteria.Path<?> path, Collection<?> values) {
        if (values != null && !values.isEmpty()) {
            target.add(path.in(values));
        }
    }
}
