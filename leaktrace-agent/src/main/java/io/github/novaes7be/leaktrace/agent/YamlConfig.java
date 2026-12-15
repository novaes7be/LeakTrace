package io.github.novaes7be.leaktrace.agent;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.core.config.AllowlistEntry;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;

/**
 * Lê o {@code leaktrace.yml}: mesmas chaves das propriedades {@code leaktrace.*} do starter.
 *
 * <pre>{@code
 * leaktrace:
 *   alert-only: false
 *   minimum-severity: MEDIUM
 *   rules:
 *     - id: br.cpf
 *       enabled: true
 *       severity: CRITICAL
 *       action: BLOCK
 *   allowlist:
 *     - rule-id: br.cpf            # opcional
 *       location-pattern: com.acme.audit.*
 *       reason: logger de auditoria já mascara
 * }</pre>
 *
 * <p>A raiz {@code leaktrace:} é opcional. Chave desconhecida, tipo errado ou YAML malformado
 * viram {@link InvalidConfigException}, com mensagem que nunca inclui valores do arquivo além de
 * nomes de chave (o arquivo não deve conter dado sensível, mas a mensagem vai para o log).
 * Parser em modo seguro: só mapas, listas e escalares, sem tags de classe.
 */
final class YamlConfig {

    private static final Set<String> ROOT = Set.of("alert-only", "minimum-severity", "rules", "allowlist");
    private static final Set<String> RULE = Set.of("id", "enabled", "severity", "action");
    private static final Set<String> ALLOW = Set.of("rule-id", "location-pattern", "reason");
    private static final int MAX_BYTES = 1 << 20;

    private YamlConfig() {
    }

    /** Erro de leitura ou de conteúdo do arquivo de configuração. */
    static final class InvalidConfigException extends Exception {

        private static final long serialVersionUID = 1L;

        InvalidConfigException(String message, Throwable cause) {
            super(message, cause);
        }

        InvalidConfigException(String message) {
            super(message);
        }
    }

    static LeakTraceConfig read(Path file) throws InvalidConfigException {
        try {
            if (Files.size(file) > MAX_BYTES) {
                throw new InvalidConfigException("arquivo maior que 1 MB");
            }
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                return parse(reader);
            }
        } catch (IOException unreadable) {
            throw new InvalidConfigException("não foi possível ler: " + unreadable.getClass().getSimpleName(),
                unreadable);
        }
    }

    static LeakTraceConfig parse(Reader reader) throws InvalidConfigException {
        Object document;
        try {
            document = new Load(LoadSettings.builder().setAllowDuplicateKeys(false).build()).loadFromReader(reader);
        } catch (YamlEngineException malformed) {
            throw new InvalidConfigException("YAML malformado", malformed);
        }
        if (document == null) {
            return LeakTraceConfig.defaults();
        }
        Map<String, Object> root = map(document, "raiz");
        if (root.size() == 1 && root.containsKey("leaktrace")) {
            Object inner = root.get("leaktrace");
            if (inner == null) {
                return LeakTraceConfig.defaults();
            }
            root = map(inner, "leaktrace");
        }
        known(root, ROOT, "leaktrace");
        try {
            return new LeakTraceConfig(rules(root.get("rules")), allowlist(root.get("allowlist")),
                bool(root.get("alert-only"), "alert-only", false),
                severity(root.get("minimum-severity"), "minimum-severity").orElse(Severity.LOW));
        } catch (IllegalArgumentException | NullPointerException invalid) {
            throw new InvalidConfigException(invalid.getMessage(), invalid);
        }
    }

    private static List<RuleConfig> rules(Object value) throws InvalidConfigException {
        List<RuleConfig> rules = new ArrayList<>();
        for (Object item : list(value, "rules")) {
            Map<String, Object> rule = map(item, "rules[]");
            known(rule, RULE, "rules[]");
            String id = text(rule.get("id"), "rules[].id");
            if (id == null) {
                throw new InvalidConfigException("rules[].id é obrigatório");
            }
            Optional<Action> action = Optional.empty();
            if (rule.get("action") != null) {
                action = Optional.of(enumValue(Action.class, rule.get("action"), "rules[].action"));
            }
            rules.add(new RuleConfig(id, bool(rule.get("enabled"), "rules[].enabled", true),
                severity(rule.get("severity"), "rules[].severity"), action));
        }
        return rules;
    }

    private static List<AllowlistEntry> allowlist(Object value) throws InvalidConfigException {
        List<AllowlistEntry> entries = new ArrayList<>();
        for (Object item : list(value, "allowlist")) {
            Map<String, Object> entry = map(item, "allowlist[]");
            known(entry, ALLOW, "allowlist[]");
            String pattern = text(entry.get("location-pattern"), "allowlist[].location-pattern");
            String reason = text(entry.get("reason"), "allowlist[].reason");
            entries.add(new AllowlistEntry(Optional.ofNullable(text(entry.get("rule-id"), "allowlist[].rule-id")),
                pattern == null ? "" : pattern, reason == null ? "" : reason));
        }
        return entries;
    }

    private static void known(Map<String, Object> map, Set<String> keys, String where) throws InvalidConfigException {
        for (String key : map.keySet()) {
            if (!keys.contains(key)) {
                throw new InvalidConfigException("chave desconhecida em " + where + ": " + key);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value, String where) throws InvalidConfigException {
        if (!(value instanceof Map<?, ?> map)) {
            throw new InvalidConfigException(where + " deve ser um mapa");
        }
        for (Object key : map.keySet()) {
            if (!(key instanceof String)) {
                throw new InvalidConfigException("chave não textual em " + where);
            }
        }
        return (Map<String, Object>) map;
    }

    private static List<?> list(Object value, String where) throws InvalidConfigException {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new InvalidConfigException(where + " deve ser uma lista");
        }
        return list;
    }

    private static String text(Object value, String where) throws InvalidConfigException {
        if (value == null) {
            return null;
        }
        if (value instanceof String string) {
            return string;
        }
        throw new InvalidConfigException(where + " deve ser texto");
    }

    private static boolean bool(Object value, String where, boolean absent) throws InvalidConfigException {
        if (value == null) {
            return absent;
        }
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw new InvalidConfigException(where + " deve ser true ou false");
    }

    private static Optional<Severity> severity(Object value, String where) throws InvalidConfigException {
        return value == null ? Optional.empty() : Optional.of(enumValue(Severity.class, value, where));
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, Object value, String where)
        throws InvalidConfigException {
        String name = text(value, where);
        try {
            return Enum.valueOf(type, name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new InvalidConfigException(where + " inválido; use um de " + List.of(type.getEnumConstants()),
                unknown);
        }
    }
}
