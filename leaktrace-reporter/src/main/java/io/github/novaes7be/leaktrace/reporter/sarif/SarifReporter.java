package io.github.novaes7be.leaktrace.reporter.sarif;

import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.reporter.file.FileReporter;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Grava SARIF 2.1.0 ({@link SarifReport}) no shutdown, para CI (GitHub Code Scanning, Action).
 *
 * <p>Desligado por padrão: liga com a propriedade de sistema {@value #PATH_PROPERTY} apontando
 * o arquivo (ex.: {@code leaktrace.sarif}). Limites e garantias em {@link FileReporter}.
 */
public final class SarifReporter extends FileReporter {

    public static final String ID = "sarif";
    public static final String PATH_PROPERTY = "leaktrace.report.sarif";

    /** Lê o caminho de {@value #PATH_PROPERTY}; ausente = desligado. */
    public SarifReporter() {
        this(resolve(System.getProperty(PATH_PROPERTY), null), Clock.systemUTC());
    }

    /** @param file destino; {@code null} desliga o reporter */
    public SarifReporter(Path file, Clock clock) {
        super(file, clock);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    protected String render(Instant generatedAt, long dropped, List<TaintEvent> events) {
        return SarifReport.render(generatedAt, dropped, events);
    }
}
