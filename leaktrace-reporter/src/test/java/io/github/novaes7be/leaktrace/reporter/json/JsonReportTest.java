package io.github.novaes7be.leaktrace.reporter.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.PropagationStep;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.event.SinkRef;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.testing.FakeRule;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonReportTest {

    private static final Instant GENERATED = Instant.parse("2026-12-10T12:00:00Z");

    @TempDir
    Path dir;

    /** Evento com todos os campos exercitados: caminho, arquivo nulo, linha -1, texto difícil. */
    static TaintEvent rich() {
        CodeLocation noFile = new CodeLocation("a.B$C", "lambda$x$0", null, -1);
        return new TaintEvent(SensitiveType.CREDIT_CARD, "**** 1111 \"q\" \\ \n\t é ✓ \u0001",
            new Origin(Origin.Kind.RULE, "card.pan", TestData.CALL_SITE),
            List.of(new PropagationStep("String.concat", noFile), new PropagationStep("StringBuilder.append",
                new CodeLocation("x.Y", "z", "Y.java", 7))),
            new SinkRef("http.servlet", SinkType.HTTP_RESPONSE, noFile), Severity.HIGH,
            Instant.parse("2026-12-10T12:00:00.123456789Z"));
    }

    @Test
    void roundTripRebuildsTheSameEvents() throws Exception {
        List<TaintEvent> events = List.of(TestData.event(), rich(),
            TestData.event(SensitiveType.PASSWORD, Severity.CRITICAL));
        JsonReport report = new JsonReport(GENERATED, 3, events);
        Path file = dir.resolve("sub/dir/leaktrace-report.json");

        report.write(file);

        assertEquals(report, JsonReport.read(file));
        assertEquals(report, JsonReport.parse(report.toJson()));
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count(), "arquivo temporário sobrou");
        }
    }

    @Test
    void emptyReportRoundTripsAndOutputIsAscii() {
        JsonReport empty = new JsonReport(GENERATED, 0, List.of());
        assertEquals(empty, JsonReport.parse(empty.toJson()));

        String json = new JsonReport(GENERATED, 0, List.of(rich())).toJson();
        assertTrue(json.chars().allMatch(c -> c >= 0x20 && c < 0x7f || c == '\n'), json);
        assertTrue(json.contains("\"schemaVersion\": 1"));
        assertTrue(json.contains("\"fileName\": null"));
    }

    @Test
    void neverContainsTheRawValue() {
        String json = new JsonReport(GENERATED, 0, List.of(TestData.event())).toJson();

        assertFalse(json.contains(FakeRule.DEFAULT_MARKER), "valor bruto no relatório");
    }

    @Test
    void acceptsStandardJsonFormatting() {
        String json = """
            { "schemaVersion" : 1 , "generatedAt":"2026-12-10T12:00:00Z","dropped":0,
              "extra": [true, false, null, 1.5e3, -2, {"a": "\\u00e9\\/\\b\\f\\r"}],
              "events": [] }
            """;

        assertEquals(new JsonReport(GENERATED, 0, List.of()), JsonReport.parse(json));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "{", "[]",
        "{\"schemaVersion\": 2, \"generatedAt\": \"2026-12-10T12:00:00Z\", \"dropped\": 0, \"events\": []}",
        "{\"schemaVersion\": 1, \"generatedAt\": \"2026-12-10T12:00:00Z\", \"dropped\": 0}",
        "{\"schemaVersion\": 1} x", "{\"a\": tru}", "{\"a\": \"sem fim}",
        "{\"a\": \"\\q\"}", "{\"a\": \"\\u12\"}",
        "{\"a\" 1}", "{a: 1}", "{\"a\": -}", "{\"a\": [1 2]}", "{\"schemaVersion\": \"1\"}",
        "{\"schemaVersion\": 1, \"generatedAt\": \"x\", \"dropped\": 0, \"events\": [1]}"})
    void rejectsInvalidReports(String json) {
        assertThrows(RuntimeException.class, () -> JsonReport.parse(json));
    }
}
