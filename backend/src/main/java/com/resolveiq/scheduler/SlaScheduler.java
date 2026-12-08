package com.resolveiq.scheduler;

import com.resolveiq.service.SlaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.scheduling.enabled", matchIfMissing = true)
public class SlaScheduler {

    private static final int MAX_BATCHES = 20;

    private final SlaService slaService;

    @Scheduled(initialDelayString = "PT15S", fixedDelayString = "${app.scheduling.sla-check-interval}")
    public void checkDeadlines() {
        int total = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            int handled = slaService.escalateOverdue();
            total += handled;
            if (handled == 0) {
                break;
            }
        }
        if (total > 0) {
            log.info("SLA check escalated {} ticket(s)", total);
        }
        slaService.publishWarnings();
    }
}
