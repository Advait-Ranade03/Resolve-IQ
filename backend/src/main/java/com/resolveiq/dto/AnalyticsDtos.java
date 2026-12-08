package com.resolveiq.dto;

import com.resolveiq.enums.TicketCategory;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class AnalyticsDtos {

    private AnalyticsDtos() {
    }

    /** open, critical and overdue describe right now; the rest covers the selected period. */
    public record Totals(long total, long resolved, long open, long criticalOpen, long overdue, long slaBreached,
                         Double avgResolutionMinutes, Double avgFirstResponseMinutes) {
    }

    public record Count(String key, long count) {
    }

    public record DailyVolume(LocalDate day, long created, long resolved) {
    }

    /** Edited counts as useful but not accepted; the rate is accepted over all decided suggestions. */
    public record AiQuality(long generated, long fallback, long accepted, long edited, long rejected,
                            Double acceptanceRate, Double avgLatencyMs) {
    }

    public record RecurringIncident(UUID ticketId, String reference, String title, TicketCategory category,
                                    long occurrences) {
    }

    public record AnalyticsResponse(int days, Totals totals, List<Count> byDepartment, List<Count> byCategory,
                                    List<Count> byPriority, List<Count> byStatus, List<DailyVolume> volume,
                                    AiQuality aiQuality, List<RecurringIncident> recurring) {
    }

    /** Personal numbers: tickets raised by an employee, assigned to an engineer, or all for an admin. */
    public record DashboardResponse(long open, long inProgress, long waitingForUser, long resolvedLast30Days,
                                    long critical, long overdue, long unassigned) {
    }
}
