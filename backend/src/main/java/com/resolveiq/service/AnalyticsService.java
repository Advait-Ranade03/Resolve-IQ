package com.resolveiq.service;

import com.resolveiq.dto.AnalyticsDtos.AiQuality;
import com.resolveiq.dto.AnalyticsDtos.AnalyticsResponse;
import com.resolveiq.dto.AnalyticsDtos.Count;
import com.resolveiq.dto.AnalyticsDtos.DailyVolume;
import com.resolveiq.dto.AnalyticsDtos.DashboardResponse;
import com.resolveiq.dto.AnalyticsDtos.RecurringIncident;
import com.resolveiq.dto.AnalyticsDtos.Totals;
import com.resolveiq.repository.AnalyticsRepository;
import com.resolveiq.security.AuthenticatedUser;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The overview needs eight independent aggregations. They run side by side, so the page waits for the
 * slowest rather than for the sum. The pool is small to leave most connections to normal requests.
 */
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private final AnalyticsRepository repository;
    private final DuplicateDetectionService duplicates;
    private final ExecutorService executor = Executors.newFixedThreadPool(4,
            Thread.ofPlatform().name("analytics-", 0).daemon().factory());

    public AnalyticsResponse overview(int days) {
        CompletableFuture<Totals> totals = async(() -> repository.totals(days));
        CompletableFuture<List<Count>> departments = async(() -> repository.byDepartment(days));
        CompletableFuture<List<Count>> categories = async(() -> repository.byCategory(days));
        CompletableFuture<List<Count>> priorities = async(() -> repository.byPriority(days));
        CompletableFuture<List<Count>> statuses = async(() -> repository.byStatus(days));
        CompletableFuture<List<DailyVolume>> volume = async(() -> repository.volume(days));
        CompletableFuture<AiQuality> ai = async(() -> repository.aiQuality(days));
        CompletableFuture<List<RecurringIncident>> recurring = async(() -> duplicates.recurringIncidents(days));
        try {
            CompletableFuture.allOf(totals, departments, categories, priorities, statuses, volume, ai, recurring).join();
        } catch (CompletionException e) {
            throw e.getCause() instanceof RuntimeException r ? r : e;
        }
        return new AnalyticsResponse(days, totals.join(), departments.join(), categories.join(), priorities.join(),
                statuses.join(), volume.join(), ai.join(), recurring.join());
    }

    public DashboardResponse dashboard(AuthenticatedUser user) {
        if (user.isAdmin()) {
            return repository.dashboard(null, null);
        }
        if (user.isStaff()) {
            return repository.dashboard(null, user.id());
        }
        DashboardResponse own = repository.dashboard(user.id(), null);
        // The size of the support queue is not an employee's business.
        return new DashboardResponse(own.open(), own.inProgress(), own.waitingForUser(), own.resolvedLast30Days(),
                own.critical(), own.overdue(), 0);
    }

    private <T> CompletableFuture<T> async(Supplier<T> query) {
        return CompletableFuture.supplyAsync(query, executor);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
