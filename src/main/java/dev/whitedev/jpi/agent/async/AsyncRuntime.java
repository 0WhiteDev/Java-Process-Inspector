package dev.whitedev.jpi.agent.async;

import dev.whitedev.jpi.agent.trace.TraceRuntime;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class AsyncRuntime {
    private static final int MAX_TASKS = 1000;
    private static final int MAX_EVENTS = 6000;
    private static final AtomicLong IDS = new AtomicLong();
    private static final ThreadLocal<Task> ACTIVE = new ThreadLocal<>();
    private static volatile Recording recording;

    private AsyncRuntime() {
    }

    static void enable(long epoch, long duration) {
        recording = new Recording(epoch, System.nanoTime() + duration * 1_000_000_000L);
    }

    static void disable(long epoch) {
        Recording current = recording;
        if (current != null && current.epoch == epoch) current.enabled = false;
    }

    static String events(long epoch) {
        Recording current = recording;
        return current != null && current.epoch == epoch ? current.drain() : "S\t0\t0\t0\n";
    }

    static boolean active(long epoch) {
        return enabled(epoch) != null;
    }

    static void discard(long epoch) {
        Recording current = recording;
        if (current != null && current.epoch == epoch) recording = null;
    }

    private static Recording enabled(long epoch) {
        Recording current = recording;
        return current != null && current.epoch == epoch && current.active() ? current : null;
    }

    private static Task submit(long epoch, String site) {
        Recording current = enabled(epoch);
        return current == null ? null : current.submit(site);
    }

    public static Runnable runnable(Runnable action, long epoch, String site) {
        Task task = action == null ? null : submit(epoch, site);
        return task == null ? action : () -> {
            Task previous = enter(task);
            try {
                action.run();
            } finally {
                leave(task, previous);
            }
        };
    }

    public static <T> Callable<T> callable(Callable<T> action, long epoch, String site) {
        Task task = action == null ? null : submit(epoch, site);
        return task == null ? action : () -> {
            Task previous = enter(task);
            try {
                return action.call();
            } finally {
                leave(task, previous);
            }
        };
    }

    public static <T> Supplier<T> supplier(Supplier<T> action, long epoch, String site) {
        Task task = action == null ? null : submit(epoch, site);
        return task == null ? action : () -> {
            Task previous = enter(task);
            try {
                return action.get();
            } finally {
                leave(task, previous);
            }
        };
    }

    public static <T, R> Function<T, R> function(Function<T, R> action, long epoch, String site) {
        Task task = action == null ? null : submit(epoch, site);
        return task == null ? action : value -> {
            Task previous = enter(task);
            try {
                return action.apply(value);
            } finally {
                leave(task, previous);
            }
        };
    }

    public static <T> Consumer<T> consumer(Consumer<T> action, long epoch, String site) {
        Task task = action == null ? null : submit(epoch, site);
        return task == null ? action : value -> {
            Task previous = enter(task);
            try {
                action.accept(value);
            } finally {
                leave(task, previous);
            }
        };
    }

    public static Runnable threadBody(Runnable action, long epoch, String site) {
        return action == null || enabled(epoch) == null ? action : new ThreadBody(action);
    }

    public static void bindThread(Thread thread, Runnable action, long epoch) {
        Recording current = enabled(epoch);
        if (current == null || !(action instanceof ThreadBody)) return;
        ThreadBody body = (ThreadBody) action;
        body.thread = new WeakReference<>(thread);
        synchronized (current) {
            if (current.threads.size() < MAX_TASKS) current.threads.put(thread, new WeakReference<>(body));
            else current.dropped++;
        }
    }

    public static void startingThread(Thread thread, long epoch, String site) {
        Recording current = enabled(epoch);
        if (current == null) return;
        synchronized (current) {
            WeakReference<ThreadBody> reference = current.threads.remove(thread);
            ThreadBody body = reference == null ? null : reference.get();
            if (body != null) body.task = current.submit(site);
        }
    }

    private static Task enter(Task task) {
        Task previous = ACTIVE.get();
        ACTIVE.remove();
        Recording current = enabled(task.epoch);
        if (current != null && task.claim()) {
            ACTIVE.set(task);
            current.record(task, "START", 0);
        }
        return previous;
    }

    private static void leave(Task task, Task previous) {
        Recording current = recording;
        if (ACTIVE.get() == task && current != null && current.epoch == task.epoch && current.active())
            current.record(task, "END", 0);
        if (previous == null) ACTIVE.remove();
        else ACTIVE.set(previous);
    }

    public static void observedCall(long callId) {
        Recording current = recording;
        if (current == null || !current.active()) return;
        Task task = ACTIVE.get();
        if (task != null && current.epoch == task.epoch) current.record(task, "CALL", callId);
    }

    private static final class ThreadBody implements Runnable {
        private final Runnable action;
        private WeakReference<Thread> thread;
        private volatile Task task;

        ThreadBody(Runnable action) {
            this.action = action;
        }

        @Override
        public void run() {
            Task submitted = task;
            if (submitted == null || thread == null || thread.get() != Thread.currentThread()) {
                action.run();
                return;
            }
            Task previous = enter(submitted);
            try {
                action.run();
            } finally {
                leave(submitted, previous);
            }
        }
    }

    private static final class Task {
        final long id = IDS.incrementAndGet();
        final long epoch;
        final long submitter = Thread.currentThread().getId();
        final long parentCall = TraceRuntime.currentCallId();
        final long parentTask;
        final String site;
        private boolean started;

        Task(long epoch, String site) {
            this.epoch = epoch;
            this.site = site;
            Task parent = ACTIVE.get();
            this.parentTask = parent != null && parent.epoch == epoch ? parent.id : 0;
        }

        synchronized boolean claim() {
            if (started) return false;
            started = true;
            return true;
        }
    }

    private static final class Recording {
        final long epoch;
        final long deadline;
        final ArrayDeque<String> queue = new ArrayDeque<>();
        final Map<Thread, WeakReference<ThreadBody>> threads = new WeakHashMap<>();
        volatile boolean enabled = true;
        int tasks;
        int calls;
        long dropped;

        Recording(long epoch, long deadline) {
            this.epoch = epoch;
            this.deadline = deadline;
        }

        boolean active() {
            return enabled && System.nanoTime() < deadline;
        }

        synchronized Task submit(String site) {
            if (!active()) return null;
            if (tasks >= MAX_TASKS) {
                dropped++;
                return null;
            }
            tasks++;
            Task task = new Task(epoch, site);
            record(task, "SUBMIT", 0);
            return task;
        }

        synchronized void record(Task task, String phase, long call) {
            if (!active()) return;
            if (queue.size() >= MAX_EVENTS || ("CALL".equals(phase) && calls >= MAX_EVENTS - 3 * MAX_TASKS)) {
                dropped++;
                return;
            }
            if ("CALL".equals(phase)) calls++;
            queue.addLast(task.id + "\t" + phase + "\t" + System.currentTimeMillis() + "\t" + task.submitter + "\t"
                    + Thread.currentThread().getId() + "\t" + task.parentCall + "\t" + call + "\t" + task.parentTask + "\t" + task.site);
        }

        synchronized String drain() {
            StringBuilder output = new StringBuilder("S\t").append(active() ? 1 : 0).append('\t')
                    .append(tasks).append('\t').append(dropped).append('\n');
            while (!queue.isEmpty()) output.append(queue.removeFirst()).append('\n');
            return output.toString();
        }
    }
}
