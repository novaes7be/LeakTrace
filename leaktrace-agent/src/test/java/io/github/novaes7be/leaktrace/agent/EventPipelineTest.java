package io.github.novaes7be.leaktrace.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.config.AllowlistEntry;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.report.Reporter;
import io.github.novaes7be.leaktrace.core.testing.FakeReporter;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class EventPipelineTest {

    private final FakeReporter reporter = new FakeReporter();

    @Test
    void filtersBelowMinimumSeverity() {
        EventPipeline pipeline = new EventPipeline(
            new LeakTraceConfig(List.of(), List.of(), false, Severity.HIGH), List.of(reporter));

        pipeline.accept(List.of(TestData.event(SensitiveType.EMAIL, Severity.MEDIUM),
            TestData.event(SensitiveType.CPF, Severity.HIGH)));

        assertEquals(1, reporter.events().size());
    }

    @Test
    void reconfigureSwapsFilterAndKeepsReporters() {
        EventPipeline pipeline = new EventPipeline(LeakTraceConfig.defaults(), List.of(reporter));
        pipeline.accept(List.of(TestData.event(SensitiveType.CPF, Severity.HIGH)));

        pipeline.reconfigure(new LeakTraceConfig(List.of(), List.of(), false, Severity.CRITICAL));
        pipeline.accept(List.of(TestData.event(SensitiveType.CPF, Severity.HIGH)));

        assertEquals(1, reporter.events().size());
    }

    @Test
    void filtersAllowlistedCallSites() {
        String callSite = TestData.CALL_SITE.className() + "*";
        EventPipeline pipeline = new EventPipeline(new LeakTraceConfig(List.of(),
            List.of(new AllowlistEntry(Optional.empty(), callSite, "teste")), false, Severity.LOW), List.of(reporter));

        pipeline.accept(List.of(TestData.event()));

        assertTrue(reporter.events().isEmpty());
    }

    @Test
    void brokenReporterDoesNotStopOthersAndCloseIsOnce() {
        AtomicInteger closes = new AtomicInteger();
        Reporter broken = new Reporter() {
            @Override
            public String id() {
                return "broken";
            }

            @Override
            public void report(TaintEvent event) {
                throw new IllegalStateException("falha simulada");
            }

            @Override
            public void close() {
                closes.incrementAndGet();
                throw new IllegalStateException("falha simulada");
            }
        };
        EventPipeline pipeline = new EventPipeline(LeakTraceConfig.defaults(), List.of(broken, reporter));

        pipeline.accept(List.of(TestData.event()));
        pipeline.close();
        pipeline.close();

        assertEquals(1, reporter.events().size());
        assertEquals(1, closes.get());
        assertEquals(1, reporter.closeCalls());
    }
}
