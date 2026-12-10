package io.github.novaes7be.leaktrace.reporter.sarif;

import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.PropagationStep;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.reporter.json.Json;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SARIF 2.1.0 de uma execução, conforme o mapeamento do ADR-003.
 *
 * <ul>
 *   <li>Regra ({@code tool.driver.rules}): id da regra para origem {@code RULE}; tipo do dado
 *       para origem {@code ANNOTATION}.</li>
 *   <li>Um {@code result} por fingerprint, com {@code properties.occurrences}: o mesmo vazamento
 *       repetido em runtime não vira milhares de resultados. Detalhes vêm da 1ª ocorrência.</li>
 *   <li>Fingerprint {@code leaktrace/v1}: SHA-256 de tipo, origem, sink e call site
 *       ({@code classe#método}, sem linha, para sobreviver a deslocamentos no código). Nunca inclui
 *       o valor, nem mascarado.</li>
 *   <li>Local: {@code pacote/Arquivo.java} relativo à raiz de fontes (a Action mapeia para o
 *       caminho no repositório), mais {@code logicalLocations} com {@code classe#método}.</li>
 *   <li>{@code codeFlows}: origem, passos de propagação e call site.</li>
 *   <li>Só {@code maskedValue} nas mensagens; nenhum {@code snippet}.</li>
 * </ul>
 */
public final class SarifReport {

    public static final String SCHEMA = "https://json.schemastore.org/sarif-2.1.0.json";
    public static final String FINGERPRINT = "leaktrace/v1";
    static final String INFORMATION_URI = "https://github.com/novaes7be/LeakTrace";

    private SarifReport() {
    }

    public static String render(Instant generatedAt, long dropped, List<TaintEvent> events) {
        Map<String, Finding> findings = new LinkedHashMap<>();
        Map<String, Rule> rules = new LinkedHashMap<>();
        for (TaintEvent event : events) {
            String id = ruleId(event);
            rules.computeIfAbsent(id, key -> new Rule(key, rules.size(), event)).see(event.severity());
            findings.computeIfAbsent(fingerprint(event), key -> new Finding(key, event, id)).count++;
        }
        StringBuilder out = new StringBuilder(1024 + findings.size() * 1024);
        out.append("{\n  \"$schema\": ");
        Json.string(out, SCHEMA);
        out.append(",\n  \"version\": \"2.1.0\",\n  \"runs\": [{\n    \"tool\": {\"driver\": {\"name\": \"LeakTrace\"")
            .append(", \"informationUri\": ");
        Json.string(out, INFORMATION_URI);
        out.append(", \"rules\": [");
        int i = 0;
        for (Rule rule : rules.values()) {
            out.append(i++ == 0 ? "\n      " : ",\n      ");
            rule.write(out);
        }
        out.append(rules.isEmpty() ? "]}},\n" : "\n    ]}},\n");
        out.append("    \"invocations\": [{\"executionSuccessful\": true, \"endTimeUtc\": ");
        Json.string(out, generatedAt.toString());
        out.append("}],\n    \"results\": [");
        i = 0;
        for (Finding finding : findings.values()) {
            out.append(i++ == 0 ? "\n      " : ",\n      ");
            finding.write(out, rules.get(finding.ruleId).index);
        }
        out.append(findings.isEmpty() ? "]" : "\n    ]");
        out.append(",\n    \"properties\": {\"dropped\": ").append(dropped).append(", \"events\": ")
            .append(events.size()).append("}\n  }]\n}\n");
        return out.toString();
    }

    static String ruleId(TaintEvent event) {
        return event.origin().kind() == Origin.Kind.RULE ? event.origin().identifier() : event.dataType().name();
    }

    static String level(Severity severity) {
        return switch (severity) {
            case LOW -> "note";
            case MEDIUM -> "warning";
            case HIGH, CRITICAL -> "error";
        };
    }

    /** Escala do GitHub Code Scanning: crítico &gt; 9, alto 7–8.9, médio 4–6.9, baixo &lt; 4. */
    static String securitySeverity(Severity severity) {
        return switch (severity) {
            case LOW -> "3.0";
            case MEDIUM -> "5.0";
            case HIGH -> "8.0";
            case CRITICAL -> "9.5";
        };
    }

    static String fingerprint(TaintEvent event) {
        CodeLocation site = event.sink().callSite();
        String key = String.join("|", event.dataType().name(), event.origin().kind().name(),
            event.origin().identifier(), event.sink().sinkId(), site.className() + "#" + site.methodName());
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 é obrigatório em toda JVM", impossible);
        }
    }

    /** Caminho relativo à raiz de fontes: pacote da classe + nome do arquivo; {@code null} sem arquivo. */
    static String uri(CodeLocation location) {
        if (location.fileName() == null || location.fileName().isBlank()) {
            return null;
        }
        String className = location.className();
        int dot = className.lastIndexOf('.');
        if (dot < 0) {
            return location.fileName();
        }
        return className.substring(0, dot).replace('.', '/') + "/" + location.fileName();
    }

    private static void location(StringBuilder out, CodeLocation location, String message) {
        out.append('{');
        String uri = uri(location);
        if (uri != null) {
            out.append("\"physicalLocation\": {\"artifactLocation\": {\"uri\": ");
            Json.string(out, uri);
            out.append('}');
            if (location.lineNumber() > 0) {
                out.append(", \"region\": {\"startLine\": ").append(location.lineNumber()).append('}');
            }
            out.append("}, ");
        }
        out.append("\"logicalLocations\": [{\"fullyQualifiedName\": ");
        Json.string(out, location.className() + "#" + location.methodName());
        out.append(", \"kind\": \"function\"}]");
        if (message != null) {
            out.append(", \"message\": {\"text\": ");
            Json.string(out, message);
            out.append('}');
        }
        out.append('}');
    }

    private static boolean known(CodeLocation location) {
        return !location.equals(CodeLocation.UNKNOWN) && !location.className().equals("?");
    }

    /**
     * Local da origem. Se o agente não souber (fonte anotada: só {@code Classe#membro}), deriva do
     * identificador, pela convenção do Java: arquivo da classe mais externa, sem linha. É só uma
     * dica de local: a Action só a usa se o arquivo existir no repositório.
     */
    static CodeLocation originLocation(Origin origin) {
        if (known(origin.location())) {
            return origin.location();
        }
        String identifier = origin.identifier();
        int hash = identifier.indexOf('#');
        if (origin.kind() != Origin.Kind.ANNOTATION || hash <= 0) {
            return null;
        }
        String className = identifier.substring(0, hash);
        String simple = className.substring(className.lastIndexOf('.') + 1);
        int nested = simple.indexOf('$');
        String outer = nested > 0 ? simple.substring(0, nested) : simple;
        return new CodeLocation(className, identifier.substring(hash + 1), outer + ".java", -1);
    }

    private static final class Rule {

        private final String id;
        private final int index;
        private final String description;
        private Severity highest;

        Rule(String id, int index, TaintEvent first) {
            this.id = id;
            this.index = index;
            this.description = first.origin().kind() == Origin.Kind.RULE
                ? "Dado " + first.dataType() + " detectado pela regra " + id + " em saída da aplicação"
                : "Dado sensível " + id + " (@Sensitive) em saída da aplicação";
            this.highest = first.severity();
        }

        void see(Severity severity) {
            if (severity.isAtLeast(highest)) {
                highest = severity;
            }
        }

        void write(StringBuilder out) {
            out.append("{\"id\": ");
            Json.string(out, id);
            out.append(", \"shortDescription\": {\"text\": ");
            Json.string(out, description);
            out.append("}, \"defaultConfiguration\": {\"level\": \"").append(level(highest))
                .append("\"}, \"properties\": {\"tags\": [\"security\", \"privacy\"], \"security-severity\": \"")
                .append(securitySeverity(highest)).append("\"}}");
        }
    }

    private static final class Finding {

        private final String fingerprint;
        private final TaintEvent event;
        private final String ruleId;
        private long count;

        Finding(String fingerprint, TaintEvent event, String ruleId) {
            this.fingerprint = fingerprint;
            this.event = event;
            this.ruleId = ruleId;
        }

        void write(StringBuilder out, int ruleIndex) {
            CodeLocation site = event.sink().callSite();
            Origin origin = event.origin();
            String where = site.className() + "#" + site.methodName();
            String text = event.dataType() + " (" + event.maskedValue() + ") chega a " + event.sink().type()
                + " (" + event.sink().sinkId() + ") em " + where + ". Origem: " + origin.kind() + " "
                + origin.identifier() + "." + (count > 1 ? " Ocorrências: " + count + "." : "");
            out.append("{\"ruleId\": ");
            Json.string(out, ruleId);
            out.append(", \"ruleIndex\": ").append(ruleIndex).append(", \"level\": \"")
                .append(level(event.severity())).append("\",\n       \"message\": {\"text\": ");
            Json.string(out, text);
            out.append("},\n       \"locations\": [");
            location(out, site, null);
            out.append("],\n       \"codeFlows\": [{\"threadFlows\": [{\"locations\": [");
            List<String> steps = new ArrayList<>();
            CodeLocation start = originLocation(origin);
            if (start != null) {
                StringBuilder step = new StringBuilder("{\"location\": ");
                location(step, start, "origem: " + origin.kind() + " " + origin.identifier());
                steps.add(step.append('}').toString());
            }
            for (PropagationStep propagation : event.propagationPath()) {
                StringBuilder step = new StringBuilder("{\"location\": ");
                location(step, propagation.location(), "propagação: " + propagation.operation());
                steps.add(step.append('}').toString());
            }
            StringBuilder sink = new StringBuilder("{\"location\": ");
            location(sink, site, "sink: " + event.sink().type() + " " + event.sink().sinkId());
            steps.add(sink.append('}').toString());
            out.append(String.join(", ", steps)).append("]}]}],\n       \"partialFingerprints\": {");
            Json.string(out, FINGERPRINT);
            out.append(": ");
            Json.string(out, fingerprint);
            out.append("},\n       \"properties\": {\"occurrences\": ").append(count).append(", \"severity\": \"")
                .append(event.severity()).append("\", \"dataType\": \"").append(event.dataType())
                .append("\", \"sinkType\": \"").append(event.sink().type()).append("\"}}");
        }
    }
}
