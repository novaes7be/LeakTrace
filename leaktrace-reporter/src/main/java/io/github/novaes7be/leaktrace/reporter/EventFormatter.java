package io.github.novaes7be.leaktrace.reporter;

import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import java.util.Map;

/**
 * Texto de uma linha por evento e do resumo. Só usa campos do {@link TaintEvent}, que nunca
 * contém o valor real; ainda assim remove caracteres de controle para não permitir injeção de
 * linhas no terminal.
 */
public final class EventFormatter {

    static final String PREFIX = "[LeakTrace] ";

    private EventFormatter() {
    }

    /**
     * Ex.: {@code [LeakTrace] HIGH CPF ***.***.***-35 em LOG fake.log demo.Foo#bar(Foo.java:42)
     * origem ANNOTATION demo.Customer#cpf}.
     */
    public static String line(TaintEvent event) {
        return PREFIX + event.severity() + ' ' + event.dataType() + ' ' + clean(event.maskedValue())
            + " em " + event.sink().type() + ' ' + clean(event.sink().sinkId()) + ' '
            + location(event.sink().callSite())
            + " origem " + event.origin().kind() + ' ' + clean(event.origin().identifier())
            + (event.propagationPath().isEmpty() ? "" : " passos " + event.propagationPath().size());
    }

    /**
     * Resumo agrupado; {@code counts} tem chave {@code "TIPO SINK"}.
     *
     * @param dropped linhas em tempo real descartadas por fila cheia
     */
    public static String summary(Map<String, Long> counts, long dropped) {
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        StringBuilder out = new StringBuilder(PREFIX).append("Resumo: ").append(total)
            .append(total == 1 ? " achado" : " achados");
        counts.forEach((key, count) -> out.append(System.lineSeparator())
            .append(PREFIX).append("  ").append(key).append(": ").append(count));
        if (dropped > 0) {
            out.append(System.lineSeparator()).append(PREFIX)
                .append("  linhas omitidas (fila cheia): ").append(dropped);
        }
        return out.toString();
    }

    static String location(CodeLocation at) {
        String file = at.fileName() == null ? "?" : at.fileName();
        String line = at.lineNumber() < 0 ? "?" : Integer.toString(at.lineNumber());
        return clean(at.className()) + '#' + clean(at.methodName()) + '(' + clean(file) + ':' + line + ')';
    }

    static String clean(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(Character.isISOControl(c) ? '?' : c);
        }
        return out.toString();
    }
}
