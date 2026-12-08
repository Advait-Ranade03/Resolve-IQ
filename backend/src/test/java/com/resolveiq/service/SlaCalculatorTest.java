package com.resolveiq.service;

import static com.resolveiq.TestData.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.resolveiq.TestData;
import com.resolveiq.dto.TicketDtos.SlaState;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.TicketStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SlaCalculatorTest {

    private final Ticket ticket = TestData.ticket(TestData.user(UUID.randomUUID(), RoleName.EMPLOYEE), null, TicketStatus.OPEN);

    @Test
    void addsTargetsAndPausedTime() {
        var policy = TestData.policy(60, 480);
        assertThat(SlaCalculator.responseDue(NOW, policy)).isEqualTo("2026-03-10T13:00:00Z");
        assertThat(SlaCalculator.resolutionDue(NOW, policy, Duration.ofMinutes(30))).isEqualTo("2026-03-10T20:30:00Z");
    }

    @Test
    void isNotShiftedByDaylightSavingTime() {
        // Berlin clocks jump from 02:00 to 03:00 on 29 March 2026.
        Instant before = ZonedDateTime.parse("2026-03-29T01:30:00+01:00[Europe/Berlin]").toInstant();
        Instant due = SlaCalculator.responseDue(before, TestData.policy(60, 480));
        assertThat(Duration.between(before, due)).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void aDeadlineCountsAsMissedFromTheExactSecondItIsDue() {
        assertThat(SlaCalculator.isResponseOverdue(ticket, ticket.getResponseDueAt().minusSeconds(1))).isFalse();
        assertThat(SlaCalculator.isResponseOverdue(ticket, ticket.getResponseDueAt())).isTrue();
    }

    @Test
    void anAnsweredTicketCannotMissItsResponseTarget() {
        ticket.setFirstRespondedAt(NOW);
        assertThat(SlaCalculator.isResponseOverdue(ticket, NOW.plus(Duration.ofDays(5)))).isFalse();
    }

    @Test
    void theResolutionClockIsPausedWhileWaitingForTheUser() {
        ticket.setStatus(TicketStatus.WAITING_FOR_USER);
        ticket.setWaitingSince(NOW);
        ticket.setFirstRespondedAt(NOW);
        Instant muchLater = NOW.plus(Duration.ofDays(30));
        assertThat(SlaCalculator.isResolutionOverdue(ticket, muchLater)).isFalse();
        assertThat(SlaCalculator.state(ticket, muchLater, 80)).isEqualTo(SlaState.PAUSED);
    }

    @Test
    void warnsOnlyBetweenTheWarningPointAndTheDeadline() {
        Instant due = NOW.plus(Duration.ofMinutes(100));
        assertThat(SlaCalculator.isInWarningWindow(NOW, due, NOW.plus(Duration.ofMinutes(79)), 80)).isFalse();
        assertThat(SlaCalculator.isInWarningWindow(NOW, due, NOW.plus(Duration.ofMinutes(80)), 80)).isTrue();
        assertThat(SlaCalculator.isInWarningWindow(NOW, due, due, 80)).isFalse();
    }

    @Test
    void derivesTheDisplayedState() {
        assertThat(SlaCalculator.state(ticket, NOW, 80)).isEqualTo(SlaState.ON_TRACK);
        assertThat(SlaCalculator.state(ticket, NOW.plus(Duration.ofMinutes(55)), 80)).isEqualTo(SlaState.AT_RISK);
        assertThat(SlaCalculator.state(ticket, NOW.plus(Duration.ofMinutes(61)), 80)).isEqualTo(SlaState.BREACHED);
        ticket.setStatus(TicketStatus.RESOLVED);
        assertThat(SlaCalculator.state(ticket, NOW.plus(Duration.ofDays(9)), 80)).isEqualTo(SlaState.MET);
    }
}
