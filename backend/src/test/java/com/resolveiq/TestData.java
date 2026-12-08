package com.resolveiq;

import com.resolveiq.entity.SlaPolicy;
import com.resolveiq.entity.Ticket;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.security.AuthenticatedUser;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;

public final class TestData {

    public static final Instant NOW = Instant.parse("2026-03-10T12:00:00Z");

    private TestData() {
    }

    public static AuthenticatedUser principal(RoleName role) {
        return new AuthenticatedUser(UUID.randomUUID(), role.name().toLowerCase() + "@test.example", role.name(), Set.of(role));
    }

    /** Stand-in for a stored user; roles are stubbed because Role rows belong to the database. */
    public static User user(UUID id, RoleName role) {
        User user = new User() {
            @Override
            public Set<RoleName> roleNames() {
                return Set.of(role);
            }
        };
        user.setFullName("Test " + role);
        user.setEmail(role.name().toLowerCase() + "@test.example");
        user.setActive(true);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    public static User user(AuthenticatedUser principal) {
        return user(principal.id(), principal.roles().iterator().next());
    }

    public static SlaPolicy policy(int responseMinutes, int resolutionMinutes) {
        return SlaPolicy.builder().priority(TicketPriority.MEDIUM).responseMinutes(responseMinutes)
                .resolutionMinutes(resolutionMinutes).build();
    }

    public static Ticket ticket(User requester, User assignee, TicketStatus status) {
        Ticket t = Ticket.builder().ticketNumber(1001L).title("VPN drops").description("The VPN drops every few minutes")
                .status(status).priority(TicketPriority.MEDIUM).category(TicketCategory.NETWORK)
                .supportTeam(SupportTeam.NETWORK_OPERATIONS).requester(requester).assignee(assignee)
                .responseDueAt(NOW.plus(Duration.ofHours(1))).resolutionDueAt(NOW.plus(Duration.ofHours(8)))
                .slaStartedAt(NOW).build();
        t.setCreatedAt(NOW);
        ReflectionTestUtils.setField(t, "id", UUID.randomUUID());
        return t;
    }
}
