package io.github.novaes7be.leaktrace.reporter.file;

import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.report.Reporter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Base dos reporters que gravam um arquivo no {@link #close()} (shutdown do agente).
 *
 * <p>{@code report} só enfileira (nunca bloqueia nem lança); acima de {@link #MAX_EVENTS} eventos
 * o excedente é contado como descartado. A gravação é atômica (temporário + move); falha vira
 * aviso, sem derrubar o shutdown. Arquivo {@code null} desliga o reporter.
 */
public abstract class FileReporter implements Reporter {

    public static final int MAX_EVENTS = 10_000;
    private static final System.Logger LOG = System.getLogger("io.github.novaes7be.leaktrace");

    private final Path file;
    private final Clock clock;
    private final Queue<TaintEvent> events = new ConcurrentLinkedQueue<>();
    private final AtomicInteger size = new AtomicInteger();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicBoolean closed = new AtomicBoolean();

    protected FileReporter(Path file, Clock clock) {
        this.file = file;
        this.clock = clock;
    }

    /**
     * Caminho configurado numa propriedade de sistema: ausente ou vazio = {@code defaultFile}
     * ({@code null} = desligado por padrão); {@code off} = desligado.
     */
    public static Path resolve(String configured, String defaultFile) {
        if (configured == null || configured.isBlank()) {
            return defaultFile == null ? null : Path.of(defaultFile);
        }
        if (configured.trim().toLowerCase(Locale.ROOT).equals("off")) {
            return null;
        }
        return Path.of(configured.trim());
    }

    /** Destino do relatório ou {@code null} se desligado. */
    public final Path file() {
        return file;
    }

    /** Conteúdo do arquivo para os eventos da execução. */
    protected abstract String render(Instant generatedAt, long dropped, List<TaintEvent> events);

    @Override
    public final void report(TaintEvent event) {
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
    public final void close() {
        if (file == null || !closed.compareAndSet(false, true)) {
            return;
        }
        try {
            writeAtomically(file, render(clock.instant(), dropped.get(), List.copyOf(events)));
        } catch (Throwable error) {
            LOG.log(System.Logger.Level.WARNING, "[LeakTrace] relatório {0} não gravado em {1}: {2}",
                id(), file, error.getClass().getSimpleName());
        }
    }

    /** Grava {@code content} em {@code file} via temporário + move, criando os diretórios. */
    public static void writeAtomically(Path file, String content) throws IOException {
        Path target = file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temporary, content, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
