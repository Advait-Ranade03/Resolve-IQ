package com.resolveiq.ai;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/** Runs a blocking call with a hard upper limit, whatever the HTTP client underneath does. */
@Component
public class TimeLimiter {

    private final ExecutorService executor;

    public TimeLimiter(@Qualifier("aiCallExecutor") ExecutorService executor) {
        this.executor = executor;
    }

    public <T> T call(Callable<T> task, Duration limit) throws TimeoutException, InterruptedException {
        Future<T> future = executor.submit(task);
        try {
            return future.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        } finally {
            future.cancel(true); // no effect when finished; interrupts the HTTP call otherwise
        }
    }
}
