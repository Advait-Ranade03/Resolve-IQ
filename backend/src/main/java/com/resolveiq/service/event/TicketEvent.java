package com.resolveiq.service.event;

import com.resolveiq.enums.TicketStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Domain events published by the ticket services and observed by notifications and AI processing.
 * Sealed, so a switch over the events is checked for completeness by the compiler.
 */
public sealed interface TicketEvent {

    UUID ticketId();

    /** Identifies this occurrence. Handling the same key twice must have no further effect. */
    String key();

    record Created(UUID ticketId) implements TicketEvent {
        @Override
        public String key() {
            return "created:" + ticketId;
        }
    }

    record Assigned(UUID ticketId, UUID actorId, UUID assigneeId, UUID occurrence) implements TicketEvent {
        @Override
        public String key() {
            return "assigned:" + occurrence;
        }
    }

    record StatusChanged(UUID ticketId, UUID actorId, TicketStatus from, TicketStatus to, UUID occurrence)
            implements TicketEvent {
        @Override
        public String key() {
            return "status:" + occurrence;
        }
    }

    record Commented(UUID ticketId, UUID actorId, UUID commentId, boolean internal) implements TicketEvent {
        @Override
        public String key() {
            return "comment:" + commentId;
        }
    }

    enum SlaTarget {
        RESPONSE, RESOLUTION
    }

    /** The due time is part of the key: a recalculated deadline may warn again, the same one never does. */
    record SlaWarning(UUID ticketId, SlaTarget target, Instant dueAt) implements TicketEvent {
        @Override
        public String key() {
            return "sla-warning:%s:%s:%d".formatted(ticketId, target, dueAt.getEpochSecond());
        }
    }

    record SlaBreached(UUID ticketId, SlaTarget target, Instant dueAt) implements TicketEvent {
        @Override
        public String key() {
            return "sla-breach:%s:%s:%d".formatted(ticketId, target, dueAt.getEpochSecond());
        }
    }
}
