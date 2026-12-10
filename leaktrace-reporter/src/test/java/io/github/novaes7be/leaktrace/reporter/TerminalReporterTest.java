package io.github.novaes7be.leaktrace.reporter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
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
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;

class TerminalReporterTest {

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);

    @Test
    void writesOneLinePerEventAndSummaryOnClose() {
        TerminalReporter reporter = new TerminalReporter(out, 16);
        reporter.report(TestData.event(SensitiveType.CPF, Severity.HIGH));
        reporter.report(TestData.event(SensitiveType.CPF, Severity.HIGH));
        reporter.report(TestData.event(SensitiveType.PASSWORD, Severity.CRITICAL));
        reporter.report(null);

        reporter.close();

        String text = output();
        assertEquals(3, text.lines().filter(line -> line.contains(" em LOG ")).count());
        assertTrue(text.contains("Resumo: 3 achados"));
        assertTrue(text.contains("CPF LOG: 2"));
        assertTrue(text.contains("PASSWORD LOG: 1"));
        assertEquals("terminal", reporter.id());
    }

    @Test
    void closeIsIdempotentAndLaterReportsAreIgnored() {
        TerminalReporter reporter = new TerminalReporter(out, 4);
        reporter.close();
        reporter.report(TestData.event());
        reporter.close();

        String text = output();
        assertEquals(1, text.lines().filter(line -> line.contains("Resumo")).count());
        assertTrue(text.contains("Resumo: 0 achados"));
    }

    @Test
    void neverPrintsTheRawMarker() {
        FakeRule rule = new FakeRule();
        TaintEvent event = new TaintEvent(SensitiveType.TOKEN, rule.mask(FakeRule.DEFAULT_MARKER),
            new Origin(Origin.Kind.RULE, rule.id(), CodeLocation.UNKNOWN),
            List.of(new PropagationStep("String.concat", CodeLocation.UNKNOWN)),
            new SinkRef("fake.log", SinkType.LOG, CodeLocation.UNKNOWN), Severity.HIGH, TestData.NOW);
        TerminalReporter reporter = new TerminalReporter(out, 4);

        reporter.report(event);
        reporter.close();

        String text = output();
        assertFalse(text.contains(FakeRule.DEFAULT_MARKER));
        assertTrue(text.contains("passos 1"));
        assertTrue(text.contains("?#?(?:?)"));
    }

    @Test
    void fullQueueDoesNotBlockAndIsCountedInSummary() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        PrintStream stuck = new PrintStream(new OutputStream() {
            @Override
            public void write(int b) {
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                buffer.write(b);
            }
        }, true, StandardCharsets.UTF_8);
        TerminalReporter reporter = new TerminalReporter(stuck, 2);

        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            for (int i = 0; i < 1000; i++) {
                reporter.report(TestData.event());
            }
        });
        release.countDown();
        reporter.close();

        String text = output();
        assertTrue(text.contains("Resumo: 1000 achados"), text);
        assertTrue(text.contains("linhas omitidas (fila cheia)"), text);
    }

    @Test
    void formatterRemovesControlCharacters() {
        TaintEvent event = new TaintEvent(SensitiveType.OTHER, "a\nb", TestData.ORIGIN, List.of(),
            new SinkRef("x\r", SinkType.EXCEPTION, TestData.CALL_SITE), Severity.LOW, TestData.NOW);

        String line = EventFormatter.line(event);

        assertFalse(line.contains("\n") || line.contains("\r"));
        assertTrue(line.contains("a?b"));
        assertTrue(EventFormatter.summary(Map.of("CPF LOG", 1L), 0).contains("Resumo: 1 achado"));
    }

    private String output() {
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
