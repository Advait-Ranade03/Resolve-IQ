package com.resolveiq.enums;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Ticket lifecycle. The allowed transitions live with the states themselves, so no service can
 * move a ticket along a path that is not declared here.
 */
public enum TicketStatus {
    OPEN, TRIAGED, ASSIGNED, IN_PROGRESS, WAITING_FOR_USER, RESOLVED, CLOSED, REOPENED;

    private static final Map<TicketStatus, Set<TicketStatus>> TRANSITIONS = Map.of(
            OPEN, EnumSet.of(TRIAGED, ASSIGNED),
            TRIAGED, EnumSet.of(ASSIGNED),
            ASSIGNED, EnumSet.of(IN_PROGRESS),
            IN_PROGRESS, EnumSet.of(WAITING_FOR_USER, RESOLVED),
            WAITING_FOR_USER, EnumSet.of(IN_PROGRESS, RESOLVED),
            RESOLVED, EnumSet.of(CLOSED, REOPENED),
            CLOSED, EnumSet.of(REOPENED),
            REOPENED, EnumSet.of(ASSIGNED, IN_PROGRESS));

    /** States in which no more work is expected and SLA clocks are stopped. */
    public static final Set<TicketStatus> FINISHED = Set.of(RESOLVED, CLOSED);

    public boolean canTransitionTo(TicketStatus target) {
        return TRANSITIONS.get(this).contains(target);
    }

    public Set<TicketStatus> allowedTransitions() {
        return Set.copyOf(TRANSITIONS.get(this));
    }

    public boolean isFinished() {
        return FINISHED.contains(this);
    }
}
