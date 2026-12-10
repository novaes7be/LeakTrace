package io.github.novaes7be.leaktrace.reporter.sarif;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SarifReporterTest {

    @TempDir
    Path dir;

    @Test
    void offByDefaultAndOnWithProperty() {
        String previous = System.getProperty(SarifReporter.PATH_PROPERTY);
        try {
            System.clearProperty(SarifReporter.PATH_PROPERTY);
            SarifReporter off = new SarifReporter();
            off.report(TestData.event());
            off.close();
            assertNull(off.file());
            System.setProperty(SarifReporter.PATH_PROPERTY, dir.resolve("x.sarif").toString());
            assertEquals(dir.resolve("x.sarif"), new SarifReporter().file());
        } finally {
            if (previous == null) {
                System.clearProperty(SarifReporter.PATH_PROPERTY);
            } else {
                System.setProperty(SarifReporter.PATH_PROPERTY, previous);
            }
        }
    }

    @Test
    void writesSarifOnClose() throws Exception {
        Path file = dir.resolve("out/leaktrace.sarif");
        SarifReporter reporter = new SarifReporter(file,
            Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC));
        reporter.report(TestData.event());

        reporter.close();

        assertEquals("sarif", reporter.id());
        assertEquals(1, SarifReportTest.results(Files.readString(file)).size());
        assertTrue(Files.readString(file).contains("\"version\": \"2.1.0\""));
    }
}
