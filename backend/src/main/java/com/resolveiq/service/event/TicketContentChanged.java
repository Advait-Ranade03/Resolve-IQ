package com.resolveiq.service.event;

import java.util.UUID;

/** Title or description changed, so the stored embedding is out of date. */
public record TicketContentChanged(UUID ticketId) {
}
