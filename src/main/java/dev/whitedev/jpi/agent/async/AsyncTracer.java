package dev.whitedev.jpi.agent.async;

import dev.whitedev.jpi.agent.ClassTransformationCoordinator;
import dev.whitedev.jpi.agent.ClassTransformationCoordinator.Layer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class AsyncTracer {
    private static final AtomicLong EPOCHS = new AtomicLong();
    private final ClassTransformationCoordinator coordinator;
    private final List<Class<?>> installed = new ArrayList<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "jpi-async-expiry");
        thread.setDaemon(true);
        thread.setContextClassLoader(AsyncRuntime.class.getClassLoader());
        return thread;
    });
    private long epoch;
    private ScheduledFuture<?> timeout;

    public AsyncTracer(ClassTransformationCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    public synchronized String start(Map<String, Class<?>> definitions, int seconds) throws Exception {
        if (seconds < 1 || seconds > 120 || definitions.isEmpty() || definitions.size() > 8)
            throw new IOException("Select 1 to 8 loaded definitions and a duration between 1 and 120 seconds");
        if (!installed.isEmpty()) throw new IOException("Stop the existing async recording first");
        for (Class<?> type : definitions.values()) {
            ClassLoader loader = type.getClassLoader();
            if (loader == null || type.getName().startsWith("dev.whitedev.jpi.")
                    || Class.forName(AsyncRuntime.class.getName(), false, loader) != AsyncRuntime.class)
                throw new IOException("The selected definition cannot use the JPI async runtime: " + type.getName());
        }
        epoch = EPOCHS.incrementAndGet();
        long activeEpoch = epoch;
        int sites = 0;
        try {
            for (Map.Entry<String, Class<?>> item : definitions.entrySet()) {
                final String id = item.getKey();
                int[] found = {0};
                coordinator.install(item.getValue(), Layer.ASYNC_TRACER, bytes -> {
                    AsyncInstrumenter.Result result = AsyncInstrumenter.instrument(bytes, activeEpoch, id);
                    if (result.sites == 0) throw new IOException("No supported async call sites in " + id);
                    found[0] = result.sites;
                    return result.bytes;
                });
                installed.add(item.getValue());
                sites += found[0];
            }
            AsyncRuntime.enable(epoch, seconds);
            timeout = timer.schedule(this::restore, seconds, TimeUnit.SECONDS);
            return Integer.toString(sites);
        } catch (Exception error) {
            restore();
            throw error;
        }
    }

    public synchronized String stop() {
        restore();
        return events();
    }

    public synchronized String events() {
        if (timeout != null && !AsyncRuntime.active(epoch)) restore();
        String header = installed.isEmpty() || timeout != null ? "" : "W\tProbe cleanup failed; retry Stop\n";
        return header + AsyncRuntime.events(epoch);
    }

    private synchronized void restore() {
        AsyncRuntime.disable(epoch);
        if (timeout != null) {
            timeout.cancel(false);
            timeout = null;
        }
        for (Class<?> type : new ArrayList<>(installed)) {
            try {
                coordinator.remove(type, Layer.ASYNC_TRACER);
                installed.remove(type);
            } catch (Exception ignored) {
            }
        }
    }

    public synchronized void close() {
        restore();
        AsyncRuntime.discard(epoch);
        timer.shutdownNow();
    }
}
