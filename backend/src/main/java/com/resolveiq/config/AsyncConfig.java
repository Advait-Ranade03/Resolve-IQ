package com.resolveiq.config;

import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Separate pools per workload, so slow model calls can never starve notifications or scheduling.
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    /**
     * Small and bounded on purpose: a local model handles very few requests in parallel. When the
     * queue is full the submission is dropped, not lost - the row stays PENDING in the database and
     * the maintenance job submits it again.
     */
    @Bean
    ThreadPoolTaskExecutor aiWorkerExecutor(AppProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("ai-worker-");
        executor.setCorePoolSize(properties.ai().workerThreads());
        executor.setMaxPoolSize(properties.ai().workerThreads());
        executor.setQueueCapacity(200);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardPolicy());
        return executor;
    }

    @Bean
    ThreadPoolTaskExecutor notificationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("notify-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(500);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }

    /**
     * Carries the individual blocking model calls so a caller can abandon one that exceeds its time
     * limit. Virtual threads are a good fit: the threads only wait on HTTP. Concurrency stays bounded
     * by the callers.
     */
    @Bean(destroyMethod = "shutdownNow")
    ExecutorService aiCallExecutor() {
        return Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("ai-call-", 0).factory());
    }

    /** Injected wherever "now" matters, so time-dependent rules can be tested with a fixed clock. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
