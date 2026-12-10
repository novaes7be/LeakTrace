package io.github.novaes7be.leaktrace.agent.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkPolicy;
import io.github.novaes7be.leaktrace.engine.TaintEngine;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LeakTraceBridgeTest {

    private final TaintEngine engine = new TaintEngine();

    @AfterEach
    void tearDown() {
        LeakTraceBridge.uninstall();
    }

    @Test
    void isNoOpBeforeInstall() {
        String value = new String("111.444.777-35");
        LeakTraceBridge.mark(value, "CPF", "MASK", "demo.Customer#cpf");
        assertFalse(LeakTraceBridge.isActive());
        assertTrue(engine.lookup(value).isEmpty());
    }

    @Test
    void marksAnnotatedValue() {
        install();
        String value = new String("111.444.777-35");

        LeakTraceBridge.mark(value, "CPF", "MASK", "demo.Customer#cpf");
        LeakTraceBridge.mark(null, "CPF", "MASK", "x");

        TaintInfo info = engine.lookup(value).orElseThrow();
        assertEquals(SensitiveType.CPF, info.type());
        assertEquals(Action.MASK, info.action());
        assertEquals("demo.Customer#cpf", info.origin().identifier());
    }

    @Test
    void invalidTypeCountsErrorInsteadOfThrowing() {
        install();
        long before = LeakTraceBridge.errorCount();

        LeakTraceBridge.mark(new String("valor-0000"), "NAO_EXISTE", "MASK", "x");

        assertEquals(before + 1, LeakTraceBridge.errorCount());
    }

    @Test
    void reentrancyGuardBlocksNestedCalls() {
        install();
        assertTrue(LeakTraceBridge.enter());
        String value = new String("valor-aninhado");
        LeakTraceBridge.mark(value, "CPF", "MASK", "x");
        assertFalse(LeakTraceBridge.enter());
        LeakTraceBridge.exit();
        LeakTraceBridge.exit();

        assertTrue(engine.lookup(value).isEmpty());
        assertTrue(LeakTraceBridge.enter());
        LeakTraceBridge.exit();
    }

    @Test
    void stateExposesInstalledComponents() {
        install();
        LeakTraceBridge.recordError();
        assertEquals(engine, LeakTraceBridge.state().engine);
        assertTrue(LeakTraceBridge.state().sinks.isEmpty());
    }

    private void install() {
        LeakTraceBridge.install(engine, List.of(), FakeSinkPolicy.defaults(), events -> { });
    }

    @Test
    void sinkNestingIsCountedPerSinkAndNeverNegative() {
        assertTrue(LeakTraceBridge.enterSink(20));
        assertFalse(LeakTraceBridge.enterSink(20));
        assertTrue(LeakTraceBridge.enterSink(3));
        LeakTraceBridge.exitSink(3);
        LeakTraceBridge.exitSink(20);
        LeakTraceBridge.exitSink(20);
        LeakTraceBridge.exitSink(20);
        LeakTraceBridge.exitSink(99);
        assertTrue(LeakTraceBridge.enterSink(20));
        LeakTraceBridge.exitSink(20);
    }

    @Test
    void reconfigureNeedsAnInstalledAgentAndNeverThrows() {
        LeakTraceBridge.uninstall();
        assertFalse(LeakTraceBridge.reconfigure(LeakTraceConfig.defaults()));
        LeakTraceBridge.replacePolicy(FakeSinkPolicy.defaults());
        assertFalse(LeakTraceBridge.isActive());
        assertEquals(null, LeakTraceBridge.currentPolicy());

        LeakTraceBridge.install(new TaintEngine(), List.of(), FakeSinkPolicy.defaults(), events -> { });
        assertFalse(LeakTraceBridge.reconfigure(LeakTraceConfig.defaults()),
            "sem quem aplique");
        LeakTraceBridge.onReconfigure(config -> {
            throw new IllegalStateException("falha simulada");
        });
        assertFalse(LeakTraceBridge.reconfigure(LeakTraceConfig.defaults()));
        assertFalse(LeakTraceBridge.reconfigure(null));
        LeakTraceBridge.onReconfigure(
            config -> LeakTraceBridge.replacePolicy(FakeSinkPolicy.defaults().withAlertOnly()));
        assertTrue(LeakTraceBridge.reconfigure(LeakTraceConfig.defaults()));
        LeakTraceBridge.uninstall();
    }
}
