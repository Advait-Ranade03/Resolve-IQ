package com.resolveiq.ai;

/** The only ticket data an AI provider ever receives: no names, emails or departments. */
public record TicketContext(String title, String description) {
}
