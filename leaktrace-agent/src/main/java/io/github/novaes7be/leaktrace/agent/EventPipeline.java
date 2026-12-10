package io.github.novaes7be.leaktrace.agent;

import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.report.Reporter;
import io.github.novaes7be.leaktrace.rules.AllowlistMatcher;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Do sink ao reporter: descarta eventos abaixo da severidade mínima e os da allowlist, e entrega
 * o restante a cada reporter. Um reporter com erro não afeta os outros nem a aplicação.
 */
final class EventPipeline implements Consumer<List<TaintEvent>>, AutoCloseable {

    /** Filtro trocado de uma vez na reconfiguração; leitores veem o antigo ou o novo, nunca uma mistura. */
    private record Filter(Severity minimum, AllowlistMatcher allowlist) {
    }

    private volatile Filter filter;
    private final List<Reporter> reporters;
    private final AtomicBoolean closed = new AtomicBoolean();

    EventPipeline(LeakTraceConfig config, List<Reporter> reporters) {
        this.filter = filter(config);
        this.reporters = List.copyOf(reporters);
    }

    /** Troca severidade mínima e allowlist; os reporters continuam os mesmos. */
    void reconfigure(LeakTraceConfig config) {
        this.filter = filter(config);
    }

    private static Filter filter(LeakTraceConfig config) {
        return new Filter(config.minimumSeverity(), new AllowlistMatcher(config.allowlist()));
    }

    @Override
    public void accept(List<TaintEvent> events) {
        Filter current = filter;
        for (TaintEvent event : events) {
            if (!event.severity().isAtLeast(current.minimum()) || current.allowlist().isAllowed(event)) {
                continue;
            }
            for (Reporter reporter : reporters) {
                try {
                    reporter.report(event);
                } catch (Throwable error) {
                    // reporter com defeito não interrompe os demais
                }
            }
        }
    }

    /** Fecha os reporters uma única vez (shutdown da JVM). */
    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        for (Reporter reporter : reporters) {
            try {
                reporter.close();
            } catch (Throwable error) {
                // idem
            }
        }
    }
}
