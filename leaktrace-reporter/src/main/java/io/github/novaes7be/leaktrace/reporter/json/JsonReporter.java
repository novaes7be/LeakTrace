package io.github.novaes7be.leaktrace.reporter.json;

import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.report.Reporter;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Grava todos os eventos da execução em JSON no {@link #close()} (shutdown do agente).
 *
 * <p>Caminho: propriedade de sistema {@value #PATH_PROPERTY}; padrão {@value #DEFAULT_FILE} no
 * diretório atual; {@code off} desliga. Propriedade, e não argumento do agente, porque caminhos
 * podem ter vírgula, o separador dos argumentos.
 *
 * <p>{@code report} só enfileira (nunca bloqueia nem lança); acima de {@link #MAX_EVENTS} eventos
 * o excedente é contado em {@code dropped}. Falha ao gravar vira aviso, sem derrubar o shutdown.
 */
public final class JsonReporter implements Reporter {

    public static final String ID = "json";
    public static final String PATH_PROPERTY = "leaktrace.report.json";
    public static final String DEFAULT_FILE = "leaktrace-report.json";
    public static final int MAX_EVENTS = 10_000;
    private static final System.Logger LOG = System.getLogger("io.github.novaes7be.leaktrace");

    private final Path file;
    private final Clock clock;
    private final Queue<TaintEvent> events = new ConcurrentLinkedQueue<>();
    private final AtomicInteger size = new AtomicInteger();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicBoolean closed = new AtomicBoolean();

    /** Lê o caminho de {@value #PATH_PROPERTY}. */
    public JsonReporter() {
        this(resolve(System.getProperty(PATH_PROPERTY)), Clock.systemUTC());
    }

    /** @param file destino; {@code null} desliga o reporter */
    public JsonReporter(Path file, Clock clock) {
        this.file = file;
        this.clock = clock;
    }

    /** Caminho configurado: vazio/ausente = padrão; {@code off} = {@code null}. */
    static Path resolve(String configured) {
        if (configured == null || configured.isBlank()) {
            return Path.of(DEFAULT_FILE);
        }
        if (configured.trim().toLowerCase(Locale.ROOT).equals("off")) {
            return null;
        }
        return Path.of(configured.trim());
    }

    /** Destino do relatório ou {@code null} se desligado. */
    public Path file() {
        return file;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void report(TaintEvent event) {
        try {
            if (event == null || file == null || closed.get()) {
                return;
            }
            if (size.incrementAndGet() > MAX_EVENTS) {
                size.decrementAndGet();
                dropped.incrementAndGet();
                return;
            }
            events.add(event);
        } catch (Throwable error) {
            dropped.incrementAndGet();
        }
    }

    @Override
    public void close() {
        if (file == null || !closed.compareAndSet(false, true)) {
            return;
        }
        try {
            new JsonReport(clock.instant(), dropped.get(), List.copyOf(events)).write(file);
        } catch (Throwable error) {
            LOG.log(System.Logger.Level.WARNING, "[LeakTrace] relatório JSON não gravado em {0}: {1}",
                file, error.getClass().getSimpleName());
        }
    }
}
