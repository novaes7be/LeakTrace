package io.github.novaes7be.leaktrace.reporter.json;

import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.reporter.file.FileReporter;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Grava todos os eventos da execução em JSON ({@link JsonReport}) no shutdown.
 *
 * <p>Caminho: propriedade de sistema {@value #PATH_PROPERTY}; padrão {@value #DEFAULT_FILE} no
 * diretório atual; {@code off} desliga. Propriedade, e não argumento do agente, porque caminhos
 * podem ter vírgula, o separador dos argumentos. Limites e garantias em {@link FileReporter}.
 */
public final class JsonReporter extends FileReporter {

    public static final String ID = "json";
    public static final String PATH_PROPERTY = "leaktrace.report.json";
    public static final String DEFAULT_FILE = "leaktrace-report.json";

    /** Lê o caminho de {@value #PATH_PROPERTY}. */
    public JsonReporter() {
        this(resolve(System.getProperty(PATH_PROPERTY), DEFAULT_FILE), Clock.systemUTC());
    }

    /** @param file destino; {@code null} desliga o reporter */
    public JsonReporter(Path file, Clock clock) {
        super(file, clock);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    protected String render(Instant generatedAt, long dropped, List<TaintEvent> events) {
        return new JsonReport(generatedAt, dropped, events).toJson();
    }
}
