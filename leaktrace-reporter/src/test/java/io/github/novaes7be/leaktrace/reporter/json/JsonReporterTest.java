package io.github.novaes7be.leaktrace.reporter.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.core.report.Reporter;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.ServiceLoader;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonReporterTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path dir;

    @Test
    void writesAllEventsOnCloseOnlyOnce() throws Exception {
        Path file = dir.resolve("r.json");
        JsonReporter reporter = new JsonReporter(file, CLOCK);
        reporter.report(TestData.event());
        reporter.report(JsonReportTest.rich());
        reporter.report(null);
        assertFalse(Files.exists(file), "grava só no close");

        reporter.close();
        JsonReport report = JsonReport.read(file);
        assertEquals(List.of(TestData.event(), JsonReportTest.rich()), report.events());
        assertEquals(CLOCK.instant(), report.generatedAt());

        Files.delete(file);
        reporter.report(TestData.event());
        reporter.close();
        assertFalse(Files.exists(file), "close idempotente; report após close ignorado");
    }

    @Test
    void excessEventsAreCountedAsDropped() throws Exception {
        Path file = dir.resolve("r.json");
        JsonReporter reporter = new JsonReporter(file, CLOCK);
        for (int i = 0; i < JsonReporter.MAX_EVENTS + 5; i++) {
            reporter.report(TestData.event());
        }
        reporter.close();

        JsonReport report = JsonReport.read(file);
        assertEquals(JsonReporter.MAX_EVENTS, report.events().size());
        assertEquals(5, report.dropped());
    }

    @Test
    void concurrentReportsAreAllKept() throws Exception {
        Path file = dir.resolve("r.json");
        JsonReporter reporter = new JsonReporter(file, CLOCK);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        for (int t = 0; t < 8; t++) {
            pool.submit(() -> {
                start.await();
                for (int i = 0; i < 250; i++) {
                    reporter.report(TestData.event());
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        reporter.close();

        assertEquals(2000, JsonReport.read(file).events().size());
    }

    @Test
    void writeFailureNeverThrows() throws Exception {
        Path blocker = Files.writeString(dir.resolve("arquivo"), "x");
        JsonReporter reporter = new JsonReporter(blocker.resolve("r.json"), CLOCK);
        reporter.report(TestData.event());

        reporter.close();

        assertTrue(Files.isRegularFile(blocker));
    }

    @Test
    void pathComesFromPropertyWithDefaultAndOff() {
        assertEquals(Path.of("leaktrace-report.json"), JsonReporter.resolve(null, JsonReporter.DEFAULT_FILE));
        assertEquals(Path.of("leaktrace-report.json"), JsonReporter.resolve(" ", JsonReporter.DEFAULT_FILE));
        assertEquals(Path.of("out/x.json"), JsonReporter.resolve(" out/x.json ", JsonReporter.DEFAULT_FILE));
        assertNull(JsonReporter.resolve("OFF", JsonReporter.DEFAULT_FILE));
        assertNull(JsonReporter.resolve(null, null));

        String previous = System.getProperty(JsonReporter.PATH_PROPERTY);
        try {
            System.setProperty(JsonReporter.PATH_PROPERTY, "off");
            JsonReporter off = new JsonReporter();
            off.report(TestData.event());
            off.close();
            assertNull(off.file());
            System.setProperty(JsonReporter.PATH_PROPERTY, dir.resolve("p.json").toString());
            assertEquals(dir.resolve("p.json"), new JsonReporter().file());
        } finally {
            if (previous == null) {
                System.clearProperty(JsonReporter.PATH_PROPERTY);
            } else {
                System.setProperty(JsonReporter.PATH_PROPERTY, previous);
            }
        }
    }

    @Test
    void registeredForServiceLoader() {
        List<String> ids = ServiceLoader.load(Reporter.class).stream().map(p -> p.get().id()).sorted().toList();
        assertEquals(List.of("json", "sarif", "terminal"), ids);
    }
}
