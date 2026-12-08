package com.resolveiq.enums;

import static com.resolveiq.enums.TicketStatus.ASSIGNED;
import static com.resolveiq.enums.TicketStatus.CLOSED;
import static com.resolveiq.enums.TicketStatus.IN_PROGRESS;
import static com.resolveiq.enums.TicketStatus.OPEN;
import static com.resolveiq.enums.TicketStatus.REOPENED;
import static com.resolveiq.enums.TicketStatus.RESOLVED;
import static com.resolveiq.enums.TicketStatus.TRIAGED;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class TicketStatusTest {

    @ParameterizedTest
    @CsvSource({"OPEN,TRIAGED", "TRIAGED,ASSIGNED", "ASSIGNED,IN_PROGRESS", "IN_PROGRESS,WAITING_FOR_USER",
            "WAITING_FOR_USER,IN_PROGRESS", "IN_PROGRESS,RESOLVED", "RESOLVED,CLOSED", "CLOSED,REOPENED", "REOPENED,IN_PROGRESS"})
    void allowsTheNormalPath(TicketStatus from, TicketStatus to) {
        assertThat(from.canTransitionTo(to)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"OPEN,RESOLVED", "OPEN,CLOSED", "ASSIGNED,RESOLVED", "IN_PROGRESS,CLOSED", "CLOSED,IN_PROGRESS", "RESOLVED,OPEN"})
    void rejectsShortcuts(TicketStatus from, TicketStatus to) {
        assertThat(from.canTransitionTo(to)).isFalse();
    }

    @ParameterizedTest
    @EnumSource
    void everyStatusHasAWayOutAndNeverLeadsToItself(TicketStatus status) {
        assertThat(status.allowedTransitions()).isNotEmpty().doesNotContain(status, OPEN);
    }

    @Test
    void onlyResolvedAndClosedAreFinished() {
        assertThat(TicketStatus.values()).filteredOn(TicketStatus::isFinished).containsExactly(RESOLVED, CLOSED);
        assertThat(REOPENED.allowedTransitions()).contains(ASSIGNED, IN_PROGRESS).doesNotContain(TRIAGED);
    }
}
