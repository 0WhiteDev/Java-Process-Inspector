package dev.whitedev.jpi.agent.async;

import dev.whitedev.jpi.analysis.async.AsyncExecutionEvent;
import dev.whitedev.jpi.analysis.async.AsyncExecutionEvent.Batch;
import dev.whitedev.jpi.analysis.async.AsyncExecutionEvent.Phase;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AsyncTracerTest {
    @Test
    void observesHandoffsThroughActualJavaExecutorsAndThread() throws Exception {
        long epoch = 41;
        Class<?> fixture;
        try (InputStream input = AsyncTracerFixture.class.getResourceAsStream("AsyncTracerFixture.class")) {
            assertNotNull(input);
            AsyncInstrumenter.Result result = AsyncInstrumenter.instrument(input.readAllBytes(), epoch, "c:fixture");
            assertEquals(7, result.sites);
            fixture = new FixtureLoader().define(result.bytes);
        }
        AsyncRuntime.enable(epoch, 15);
        try (ExecutorService executor = Executors.newSingleThreadExecutor();
             ScheduledExecutorService scheduled = Executors.newSingleThreadScheduledExecutor();
             ForkJoinPool forkJoin = new ForkJoinPool(1)) {
            AtomicInteger runs = new AtomicInteger();
            Runnable repeated = () -> {
                runs.incrementAndGet();
                AsyncRuntime.observedCall(81);
            };
            fixture.getMethod("executor", ExecutorService.class, Runnable.class).invoke(null, executor, repeated);
            fixture.getMethod("executor", ExecutorService.class, Runnable.class).invoke(null, executor, repeated);
            assertEquals("scheduled", fixture.getMethod("scheduled", ScheduledExecutorService.class, Callable.class)
                    .invoke(null, scheduled, (Callable<String>) () -> "scheduled"));
            fixture.getMethod("forkJoin", ForkJoinPool.class, Runnable.class).invoke(null, forkJoin, repeated);
            assertEquals("before after", fixture.getMethod("stage", ExecutorService.class).invoke(null, executor));
            fixture.getMethod("thread", Runnable.class).invoke(null, repeated);
            assertEquals(4, runs.get());
        } finally {
            AsyncRuntime.disable(epoch);
        }
        Batch batch = Batch.parse(AsyncRuntime.events(epoch));
        assertEquals(7, batch.submitted());
        assertEquals(0, batch.dropped());
        var grouped = batch.events().stream().collect(Collectors.groupingBy(AsyncExecutionEvent::taskId));
        assertEquals(7, grouped.size());
        for (Map.Entry<Long, List<AsyncExecutionEvent>> entry : grouped.entrySet()) {
            var phases = entry.getValue().stream().map(AsyncExecutionEvent::phase).toList();
            assertEquals(Phase.SUBMIT, phases.getFirst());
            assertEquals(Phase.START, phases.get(1));
            assertEquals(Phase.END, phases.getLast());
            assertNotEquals(entry.getValue().get(1).submittingThreadId(), entry.getValue().get(1).threadId());
        }
        assertEquals(4, batch.events().stream().filter(event -> event.phase() == Phase.CALL && event.callId() == 81).count());
    }

    @Test
    void oldTasksAfterStopDoNotLeakIntoNextRecording() {
        long epoch = 42;
        AsyncRuntime.enable(epoch, 15);
        Runnable task = () -> AsyncRuntime.observedCall(90);
        Runnable wrapped = AsyncRuntime.runnable(task, epoch, "test");
        AsyncRuntime.disable(epoch);
        assertSame(task, AsyncRuntime.runnable(task, epoch, "test"));
        AsyncRuntime.enable(epoch + 1, 15);
        try {
            wrapped.run();
            assertTrue(Batch.parse(AsyncRuntime.events(epoch + 1)).events().isEmpty());
        } finally {
            AsyncRuntime.disable(epoch + 1);
        }
    }

    private static final class FixtureLoader extends ClassLoader {
        Class<?> define(byte[] bytes) {
            return defineClass(null, bytes, 0, bytes.length);
        }
    }
}
