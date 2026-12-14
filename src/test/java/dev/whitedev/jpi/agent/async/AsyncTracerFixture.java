package dev.whitedev.jpi.agent.async;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class AsyncTracerFixture {
    public static void executor(ExecutorService pool, Runnable task) throws Exception {
        pool.submit(task, "result").get(5, TimeUnit.SECONDS);
    }

    public static String scheduled(ScheduledExecutorService pool, Callable<String> task) throws Exception {
        return pool.schedule(task, 1L, TimeUnit.MILLISECONDS).get(5, TimeUnit.SECONDS);
    }

    public static void forkJoin(ForkJoinPool pool, Runnable task) throws Exception {
        pool.submit(task).get(5, TimeUnit.SECONDS);
    }

    public static String stage(ExecutorService pool) throws Exception {
        return CompletableFuture.supplyAsync(() -> "before", pool)
                .thenApplyAsync(value -> value + " after", pool).get(5, TimeUnit.SECONDS);
    }

    public static void thread(Runnable task) throws Exception {
        Thread worker = new Thread(task, "async-tracer-fixture");
        worker.start();
        worker.join(5000);
    }
}
