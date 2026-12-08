package com.resolveiq.service;

import com.resolveiq.dto.TicketDtos.SlaState;
import com.resolveiq.entity.SlaPolicy;
import com.resolveiq.entity.Ticket;
import java.time.Duration;
import java.time.Instant;

/**
 * Pure SLA arithmetic: no clock, no database, no framework. Everything is an {@link Instant} (UTC),
 * so daylight-saving changes and server time zones cannot shift a deadline. Targets run around the
 * clock rather than in business hours.
 */
public final class SlaCalculator {

    private SlaCalculator() {
    }

    public static Instant responseDue(Instant start, SlaPolicy policy) {
        return start.plus(Duration.ofMinutes(policy.getResponseMinutes()));
    }

    /** Time spent waiting for the employee is added back to the deadline. */
    public static Instant resolutionDue(Instant start, SlaPolicy policy, Duration paused) {
        return start.plus(Duration.ofMinutes(policy.getResolutionMinutes())).plus(paused);
    }

    public static boolean isResponseOverdue(Ticket t, Instant now) {
        return t.getFirstRespondedAt() == null && !t.getStatus().isFinished() && !now.isBefore(t.getResponseDueAt());
    }

    public static boolean isResolutionOverdue(Ticket t, Instant now) {
        return t.getWaitingSince() == null && !t.getStatus().isFinished() && !now.isBefore(t.getResolutionDueAt());
    }

    /** True once the given share of the time window has been used but the deadline has not passed. */
    public static boolean isInWarningWindow(Instant start, Instant due, Instant now, double warningPercent) {
        if (!now.isBefore(due)) {
            return false;
        }
        long total = Duration.between(start, due).toSeconds();
        long used = Duration.between(start, now).toSeconds();
        return total > 0 && used * 100.0 / total >= warningPercent;
    }

    public static SlaState state(Ticket t, Instant now, double warningPercent) {
        if (t.isResolutionBreached() || isResolutionOverdue(t, now) || isResponseOverdue(t, now)
                || (t.isResponseBreached() && !t.getStatus().isFinished())) {
            return SlaState.BREACHED;
        }
        if (t.getStatus().isFinished()) {
            return t.isResponseBreached() ? SlaState.BREACHED : SlaState.MET;
        }
        if (t.getFirstRespondedAt() == null
                && isInWarningWindow(t.getCreatedAt(), t.getResponseDueAt(), now, warningPercent)) {
            return SlaState.AT_RISK;
        }
        if (t.getWaitingSince() != null) {
            return SlaState.PAUSED;
        }
        return isInWarningWindow(t.getSlaStartedAt(), t.getResolutionDueAt(), now, warningPercent)
                ? SlaState.AT_RISK : SlaState.ON_TRACK;
    }
}
