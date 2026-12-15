package io.github.novaes7be.leaktrace.agent;

import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Argumentos do {@code -javaagent:leaktrace-agent.jar=chave=valor,...}.
 *
 * <ul>
 *   <li>{@code alertOnly=true|false}: só reporta, nunca altera a saída;</li>
 *   <li>{@code minSeverity=LOW|MEDIUM|HIGH|CRITICAL}: descarta eventos abaixo;</li>
 *   <li>{@code config=<caminho>}: arquivo YAML ({@link YamlConfig}). Sem ele, usa
 *       {@code leaktrace.yml} do diretório de trabalho, se existir.</li>
 * </ul>
 * Precedência: argumento explícito &gt; arquivo &gt; {@link LeakTraceConfig#defaults()}. Com o
 * starter, as propriedades do Spring substituem o arquivo (ADR-005), e o argumento explícito
 * continua vencendo.
 * Chave desconhecida ou valor inválido lança {@link IllegalArgumentException} (o agente é
 * desativado com aviso, para um erro de digitação não passar despercebido).
 */
final class AgentArgs {

    private AgentArgs() {
    }

    static final String CONFIG = "config";
    static final String DEFAULT_FILE = "leaktrace.yml";

    /**
     * Configuração de partida: arquivo (se houver) com os argumentos explícitos por cima. Arquivo
     * indicado e ausente, ilegível ou inválido gera aviso e cai em {@code defaults()}; o agente
     * continua ativo.
     *
     * @param workingDirectory base para caminhos relativos e para o {@code leaktrace.yml} padrão
     * @param warn             destino dos avisos (nunca recebe valores do arquivo)
     */
    static LeakTraceConfig load(String args, Path workingDirectory, Consumer<String> warn) {
        LeakTraceConfig fromArgs = parse(args);
        LeakTraceConfig fromFile = file(args, workingDirectory, warn);
        Set<String> explicit = explicitKeys(args);
        return new LeakTraceConfig(fromFile.rules(), fromFile.allowlist(),
            explicit.contains("alertOnly") ? fromArgs.alertOnly() : fromFile.alertOnly(),
            explicit.contains("minSeverity") ? fromArgs.minimumSeverity() : fromFile.minimumSeverity());
    }

    private static LeakTraceConfig file(String args, Path workingDirectory, Consumer<String> warn) {
        String configured = value(args, CONFIG);
        Path path = workingDirectory.resolve(configured == null ? DEFAULT_FILE : configured);
        if (!Files.isRegularFile(path)) {
            if (configured != null) {
                warn.accept("arquivo de configuração não encontrado (" + path + "); usando padrões");
            }
            return LeakTraceConfig.defaults();
        }
        try {
            return YamlConfig.read(path);
        } catch (YamlConfig.InvalidConfigException invalid) {
            warn.accept("configuração inválida em " + path + ": " + invalid.getMessage() + "; usando padrões");
            return LeakTraceConfig.defaults();
        }
    }

    private static String value(String args, String key) {
        if (args == null || args.isBlank()) {
            return null;
        }
        String found = null;
        for (String pair : args.split(",")) {
            String[] parts = pair.split("=", 2);
            if (parts[0].trim().equals(key) && parts.length == 2 && !parts[1].isBlank()) {
                found = parts[1].trim();
            }
        }
        return found;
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
                    case CONFIG -> {
                        // lido por load()
                    }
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
