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

    private final Severity minimum;
    private final AllowlistMatcher allowlist;
    private final List<Reporter> reporters;
    private final AtomicBoolean closed = new AtomicBoolean();

    EventPipeline(LeakTraceConfig config, List<Reporter> reporters) {
        this.minimum = config.minimumSeverity();
        this.allowlist = new AllowlistMatcher(config.allowlist());
        this.reporters = List.copyOf(reporters);
    }

    @Override
    public void accept(List<TaintEvent> events) {
        for (TaintEvent event : events) {
            if (!event.severity().isAtLeast(minimum) || allowlist.isAllowed(event)) {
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
