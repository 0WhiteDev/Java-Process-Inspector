# Async Execution Tracer

1. Attach JPI to a test JVM and select a class that submits work in **Loaded classes**.
2. Open **Async tracer**, click **Use selected class**, or enter up to eight exact definition IDs separated by commas. For ordinary threads, select the definitions containing both construction and start sites.
3. Set a duration and click **Start async trace**. Confirm that you want to temporarily instrument those definitions, then perform the action you want to observe.
4. The table shows each task's submission, entry and exit, the two thread IDs, and any observed method calls. If a task never enters the observed callback, the worker and completion columns stay empty. Exit includes both returning and throwing and is not proof of success.
5. In **Runtime timeline**, filter for **Task #ID**. In **Evidence Graph**, search for **Async task #ID** and follow **OBSERVED** links. If Live Tracer is already running on relevant methods, the graph can connect the submitting method and worker calls through exact recorded IDs. No probes are started automatically by Async tracer or Evidence Graph.

## Supported call sites

- Executor and ExecutorService: execute and the submit overloads that take Runnable or Callable.
- ScheduledExecutorService: one-shot schedule with Runnable or Callable. Periodic tasks are not wrapped.
- ForkJoinPool: execute and submit accepting Runnable or Callable. Direct ForkJoinTask submission, fork and join are not instrumented.
- CompletableFuture and CompletionStage: runAsync, supplyAsync, thenRunAsync, thenApplyAsync, thenComposeAsync and thenAcceptAsync, when called with supported callbacks. For continuation methods the submitting thread is the thread that registers the callback, not necessarily the thread that later schedules it.
- Thread: recognized Java bytecode shapes for new Thread(Runnable) and new Thread(Runnable, String), with a separate observed Thread.start call on that same object. Existing threads, subclass run methods, and virtual-thread factories are not instrumented.

Instrumentation recognizes the declared JDK call-site owner. Concrete application executor owners, framework-specific queues, Netty, Reactor, Kotlin coroutines and dedicated virtual-thread tracing are not supported. The agent does not instrument the JDK itself or correlate tasks by timestamp.

An invocation already on the stack when tracing starts keeps its old bytecode. Invoke the submitting method again after starting the tracer.

Async tracing is opt-in. The callback wrappers preserve return values and thrown exceptions, but change callback object identity, and custom executors or cancellation code may rely on that identity. Use it in controlled diagnostic sessions. A submission event records the attempt to hand off or register work, not acceptance by an executor. Records cut off by Stop or expiry stay incomplete. The transformation coordinator removes only the async layer.

The limit is 120 seconds, eight definitions, 500 call sites per definition, 1,000 tasks and 3,000 worker call links per recording. A pending queue is bounded to 6,000 events. The view reports dropped work. A saved Investigation Case retains async task and call links from its timeline. When detailed runtime capture is off, only the phases and numeric identifiers are retained, not call-site text.
