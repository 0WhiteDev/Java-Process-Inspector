package dev.whitedev.jpi.integration;

import dev.whitedev.jpi.analysis.async.AsyncExecutionEvent.Batch;
import dev.whitedev.jpi.analysis.async.AsyncExecutionEvent.Phase;
import dev.whitedev.jpi.attach.AttachService;
import dev.whitedev.jpi.attach.InspectorSession;
import dev.whitedev.jpi.attach.JvmDescriptor;
import dev.whitedev.jpi.protocol.Operation;
import dev.whitedev.jpi.search.SearchCategory;
import dev.whitedev.jpi.search.SearchEverythingService;
import fixture.async.AsyncTarget;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.File;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AsyncTracerIT {
    @Test
    @Timeout(30)
    void observesHandoffInAttachedFixtureAndRemovesItsProbeOnStop() throws Exception {
        String executable = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
        String java = Path.of(System.getProperty("java.home"), "bin", executable).toString();
        Process target = new ProcessBuilder(java, "-cp", System.getProperty("jpi.test.classes", "target/test-classes"),
                AsyncTarget.class.getName()).start();
        try {
            String pid = target.inputReader().readLine();
            assertEquals(Long.toString(target.pid()), pid);
            var service = new AttachService(new File(System.getProperty("jpi.agent.jar", "target/jpi.jar")));
            try (InspectorSession session = service.attach(new JvmDescriptor(pid, "async tracer fixture"));
                 PrintWriter input = new PrintWriter(target.getOutputStream(), true)) {
                var match = SearchEverythingService.target(session, "fixture.async.AsyncTarget").hits().stream()
                        .filter(hit -> hit.category() == SearchCategory.CLASSES && hit.className().equals(AsyncTarget.class.getName()))
                        .findFirst().orElseThrow();
                assertEquals("1", session.requestText(Operation.ASYNC_TRACE_START, "15\n" + match.classId()));
                input.println("run");
                assertEquals("done", target.inputReader().readLine());
                Batch captured = Batch.parse(session.requestText(Operation.ASYNC_TRACE_EVENTS, ""));
                assertEquals(List.of(Phase.SUBMIT, Phase.START, Phase.END), captured.events().stream().map(event -> event.phase()).toList());
                assertNotEquals(captured.events().getFirst().threadId(), captured.events().get(1).threadId());
                long task = captured.events().getFirst().taskId();
                assertTrue(captured.events().stream().allMatch(event -> event.taskId() == task));
                assertFalse(Batch.parse(session.requestText(Operation.ASYNC_TRACE_STOP, "")).active());
                input.println("run");
                assertEquals("done", target.inputReader().readLine());
                assertTrue(Batch.parse(session.requestText(Operation.ASYNC_TRACE_EVENTS, "")).events().isEmpty());
            }
        } finally {
            target.destroy();
            if (!target.waitFor(3, TimeUnit.SECONDS)) target.destroyForcibly();
        }
    }
}
