package io.github.novaes7be.leaktrace.agent;

import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Argumentos do {@code -javaagent:leaktrace-agent.jar=chave=valor,...}.
 *
 * <ul>
 *   <li>{@code alertOnly=true|false}: só reporta, nunca altera a saída;</li>
 *   <li>{@code minSeverity=LOW|MEDIUM|HIGH|CRITICAL}: descarta eventos abaixo.</li>
 * </ul>
 * Chave desconhecida ou valor inválido lança {@link IllegalArgumentException} (o agente é
 * desativado com aviso, para um erro de digitação não passar despercebido).
 */
final class AgentArgs {

    private AgentArgs() {
    }

    static LeakTraceConfig parse(String args) {
        boolean alertOnly = false;
        Severity minimum = Severity.LOW;
        if (args != null && !args.isBlank()) {
            for (String pair : args.split(",")) {
                String[] parts = pair.split("=", 2);
                String key = parts[0].trim();
                String value = parts.length == 2 ? parts[1].trim() : "";
                switch (key) {
                    case "alertOnly" -> alertOnly = parseBoolean(key, value);
                    case "minSeverity" -> minimum = parseSeverity(value);
                    default -> throw new IllegalArgumentException("argumento desconhecido: " + key);
                }
            }
        }
        return new LeakTraceConfig(List.of(), List.of(), alertOnly, minimum);
    }

    /** Chaves presentes nos argumentos: na reconfiguração pelo starter, elas vencem as propriedades. */
    static Set<String> explicitKeys(String args) {
        Set<String> keys = new HashSet<>();
        if (args != null && !args.isBlank()) {
            for (String pair : args.split(",")) {
                keys.add(pair.split("=", 2)[0].trim());
            }
        }
        return keys;
    }

    /** {@code fromSpring} com o que foi passado explicitamente em {@code args} por cima. */
    static LeakTraceConfig merge(String args, LeakTraceConfig fromSpring) {
        LeakTraceConfig fromArgs = parse(args);
        Set<String> explicit = explicitKeys(args);
        return new LeakTraceConfig(fromSpring.rules(), fromSpring.allowlist(),
            explicit.contains("alertOnly") ? fromArgs.alertOnly() : fromSpring.alertOnly(),
            explicit.contains("minSeverity") ? fromArgs.minimumSeverity() : fromSpring.minimumSeverity());
    }

    private static boolean parseBoolean(String key, String value) {
        if (value.equalsIgnoreCase("true")) {
            return true;
        }
        if (value.equalsIgnoreCase("false")) {
            return false;
        }
        throw new IllegalArgumentException(key + " espera true ou false");
    }

    private static Severity parseSeverity(String value) {
        try {
            return Severity.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("minSeverity inválida: " + value, invalid);
        }
    }
}
