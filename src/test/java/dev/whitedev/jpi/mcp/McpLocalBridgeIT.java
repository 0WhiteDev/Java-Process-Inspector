package dev.whitedev.jpi.mcp;

import com.google.gson.JsonObject;
import dev.whitedev.jpi.cases.CaseArchive;
import dev.whitedev.jpi.cases.InvestigationCase;
import dev.whitedev.jpi.evidence.EvidenceStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpLocalBridgeIT {
    @Test
    void packagedBridgeAuthenticatesSharesOnlySelectedEvidenceAndCanBeRevoked(@TempDir Path directory) throws Exception {
        try (JpiMcpRuntime runtime = new JpiMcpRuntime(directory)) {
            assertNull(runtime.bridge());
            McpLocalBridge bridge = runtime.enableBridge();
            assertThrows(IOException.class, () -> McpLocalBridge.connect(bridge.port(), "0".repeat(64)));
            String executable = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
            ProcessBuilder launch = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", executable).toString(),
                    "-Djava.awt.headless=true", "-jar", System.getProperty("jpi.agent.jar", "target/jpi.jar"),
                    "--mcp-bridge", Integer.toString(bridge.port()));
            launch.environment().put("JPI_MCP_TOKEN", bridge.token());
            Process client = launch.start();
            try (BufferedReader input = client.inputReader(StandardCharsets.UTF_8);
                 BufferedWriter output = client.outputWriter(StandardCharsets.UTF_8)) {
                assertTrue(exchange(input, output, Map.of("jsonrpc", "2.0", "id", 1, "method", "initialize",
                        "params", Map.of("protocolVersion", JpiMcpServer.VERSION))).has("result"));
                write(output, Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));
                JsonObject tools = exchange(input, output, Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/list"));
                var names = StreamSupport.stream(tools.getAsJsonObject("result").getAsJsonArray("tools").spliterator(), false)
                        .map(item -> item.getAsJsonObject().get("name").getAsString()).toList();
                assertEquals(List.of("jpi_get_session", "jpi_get_threads", "jpi_get_exceptions", "jpi_list_shared_cases",
                        "jpi_get_case_evidence", "jpi_compare_shared_cases"), names);
                assertFalse(data(call(input, output, 3, "jpi_get_session", Map.of())).get("connected").getAsBoolean());
                assertTrue(call(input, output, 4, "jpi_decompile_class", Map.of("classId", "c:x")).get("isError").getAsBoolean());
                assertTrue(data(call(input, output, 5, "jpi_list_shared_cases", Map.of())).getAsJsonArray("results").isEmpty());

                Path first = writeCase(directory.resolve("first.jpisession"), 1);
                Path second = writeCase(directory.resolve("second.jpisession"), 2);
                runtime.cases().replace(McpSharedCases.load(List.of(first, second)));
                JsonObject evidence = data(call(input, output, 6, "jpi_get_case_evidence",
                        Map.of("case", 2, "section", "nodes", "limit", 1)));
                assertEquals(1, evidence.getAsJsonArray("results").size());
                assertTrue(evidence.get("hasMore").getAsBoolean());
                assertFalse(evidence.toString().contains("private note"));
                assertFalse(evidence.toString().contains(second.toString()));
                JsonObject dataflow = data(call(input, output, 9, "jpi_get_case_evidence",
                        Map.of("case", 2, "section", "dataflow")));
                assertEquals(1, dataflow.getAsJsonArray("results").size());
                assertTrue(dataflow.toString().contains("Possible static dependencies"));
                JsonObject comparison = data(call(input, output, 7, "jpi_compare_shared_cases", Map.of()));
                assertEquals(1, comparison.getAsJsonObject("delta").getAsJsonObject("edgeCounts").get("STATIC").getAsInt());
                var previous = runtime.cases().snapshot();
                runtime.cases().replace(List.of());
                assertThrows(McpException.class, () -> runtime.cases().verify(previous));
                assertTrue(call(input, output, 8, "jpi_get_case_evidence",
                        Map.of("case", 2, "section", "nodes")).get("isError").getAsBoolean());

                runtime.disableBridge();
                assertTrue(client.waitFor(5, TimeUnit.SECONDS));
                assertEquals(0, client.exitValue());
                assertThrows(IOException.class, () -> McpLocalBridge.connect(bridge.port(), bridge.token()));
                assertNotEquals(bridge.token(), runtime.enableBridge().token());
                assertTrue(runtime.cases().snapshot().isEmpty());
            } finally {
                client.destroyForcibly();
            }
        }
    }

    private static Path writeCase(Path path, int edges) throws IOException {
        EvidenceStore graph = new EvidenceStore();
        String begin = graph.addNode("Test", "start", "Start", "", null);
        for (int index = 0; index < edges; index++) {
            String end = graph.addNode("Test", Integer.toString(index), "End", "", null);
            graph.connect(begin, end, EvidenceStore.Kind.STATIC, "Test", "Fixture");
        }
        CaseArchive.save(path, new InvestigationCase(new InvestigationCase.Manifest(CaseArchive.VERSION, "Fixture",
                1, 2, false, List.of()), null, List.of(), Map.of(), List.of(), List.of(), null,
                "", List.of(), "private note", List.of(),
                List.of(new InvestigationCase.Evidence("Data Flow", "Pinned slice", "", "sample", "()V",
                        "Possible static dependencies")), graph.snapshot()));
        return path;
    }

    private static JsonObject data(JsonObject result) {
        assertFalse(result.get("isError").getAsBoolean(), result.toString());
        return result.getAsJsonObject("structuredContent");
    }

    private static JsonObject call(BufferedReader input, BufferedWriter output, int id, String tool, Map<String, Object> args)
            throws IOException {
        return exchange(input, output, Map.of("jsonrpc", "2.0", "id", id, "method", "tools/call",
                "params", Map.of("name", tool, "arguments", args))).getAsJsonObject("result");
    }

    private static JsonObject exchange(BufferedReader input, BufferedWriter output, Map<String, Object> request)
            throws IOException {
        write(output, request);
        String line = assertTimeoutPreemptively(Duration.ofSeconds(5), input::readLine);
        return McpJson.GSON.fromJson(line, JsonObject.class);
    }

    private static void write(BufferedWriter output, Map<String, Object> request) throws IOException {
        output.write(McpJson.GSON.toJson(request));
        output.newLine();
        output.flush();
    }
}
