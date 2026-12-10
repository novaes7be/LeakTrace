package io.github.novaes7be.leaktrace.reporter.json;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.PropagationStep;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.event.SinkRef;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Conteúdo de {@code leaktrace-report.json}: os eventos de uma execução. Formato estável
 * (versão {@value #SCHEMA_VERSION}), lido também por ferramentas (SARIF, Action):
 *
 * <pre>{@code
 * {
 *   "schemaVersion": 1,
 *   "tool": "LeakTrace",
 *   "generatedAt": "2026-12-10T12:00:00Z",
 *   "dropped": 0,
 *   "events": [{
 *     "dataType": "CPF", "maskedValue": "***.***.***-35", "severity": "HIGH",
 *     "timestamp": "...",
 *     "origin": {"kind": "ANNOTATION", "identifier": "...", "location": LOCATION},
 *     "propagationPath": [{"operation": "...", "location": LOCATION}],
 *     "sink": {"sinkId": "log.slf4j", "type": "LOG", "callSite": LOCATION}
 *   }]
 * }
 * LOCATION = {"className": "...", "methodName": "...", "fileName": "..." | null, "lineNumber": 42}
 * }</pre>
 *
 * Só valores mascarados: o evento já chega assim ({@link TaintEvent#maskedValue()}).
 *
 * @param dropped eventos descartados por limite de memória
 */
public record JsonReport(Instant generatedAt, long dropped, List<TaintEvent> events) {

    public static final int SCHEMA_VERSION = 1;

    public JsonReport {
        Objects.requireNonNull(generatedAt, "generatedAt");
        events = List.copyOf(events);
    }

    public String toJson() {
        StringBuilder out = new StringBuilder(256 + events.size() * 512);
        out.append("{\n  \"schemaVersion\": ").append(SCHEMA_VERSION)
            .append(",\n  \"tool\": \"LeakTrace\",\n  \"generatedAt\": ");
        Json.string(out, generatedAt.toString());
        out.append(",\n  \"dropped\": ").append(dropped).append(",\n  \"events\": [");
        for (int i = 0; i < events.size(); i++) {
            out.append(i == 0 ? "\n    " : ",\n    ");
            event(out, events.get(i));
        }
        return out.append(events.isEmpty() ? "]\n}\n" : "\n  ]\n}\n").toString();
    }

    /** Grava em {@code file} de forma atômica (arquivo temporário + move), criando os diretórios. */
    public void write(Path file) throws IOException {
        Path target = file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temporary, toJson(), StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static JsonReport read(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    /** @throws IllegalArgumentException JSON inválido, versão desconhecida ou campo ausente */
    public static JsonReport parse(String json) {
        Map<String, Object> root = object(Json.parse(json), "raiz");
        long version = number(root, "schemaVersion");
        if (version != SCHEMA_VERSION) {
            throw new IllegalArgumentException("schemaVersion não suportada: " + version);
        }
        List<TaintEvent> events = new ArrayList<>();
        for (Object event : list(root, "events")) {
            events.add(event(object(event, "evento")));
        }
        return new JsonReport(Instant.parse(text(root, "generatedAt")), number(root, "dropped"), events);
    }

    private static void event(StringBuilder out, TaintEvent event) {
        out.append("{\"dataType\": ");
        Json.string(out, event.dataType().name());
        out.append(", \"maskedValue\": ");
        Json.string(out, event.maskedValue());
        out.append(", \"severity\": ");
        Json.string(out, event.severity().name());
        out.append(", \"timestamp\": ");
        Json.string(out, event.timestamp().toString());
        out.append(",\n     \"origin\": {\"kind\": ");
        Json.string(out, event.origin().kind().name());
        out.append(", \"identifier\": ");
        Json.string(out, event.origin().identifier());
        out.append(", \"location\": ");
        location(out, event.origin().location());
        out.append("},\n     \"propagationPath\": [");
        List<PropagationStep> path = event.propagationPath();
        for (int i = 0; i < path.size(); i++) {
            out.append(i == 0 ? "" : ", ").append("{\"operation\": ");
            Json.string(out, path.get(i).operation());
            out.append(", \"location\": ");
            location(out, path.get(i).location());
            out.append('}');
        }
        out.append("],\n     \"sink\": {\"sinkId\": ");
        Json.string(out, event.sink().sinkId());
        out.append(", \"type\": ");
        Json.string(out, event.sink().type().name());
        out.append(", \"callSite\": ");
        location(out, event.sink().callSite());
        out.append("}}");
    }

    private static void location(StringBuilder out, CodeLocation location) {
        out.append("{\"className\": ");
        Json.string(out, location.className());
        out.append(", \"methodName\": ");
        Json.string(out, location.methodName());
        out.append(", \"fileName\": ");
        Json.string(out, location.fileName());
        out.append(", \"lineNumber\": ").append(location.lineNumber()).append('}');
    }

    private static TaintEvent event(Map<String, Object> json) {
        Map<String, Object> origin = object(json.get("origin"), "origin");
        Map<String, Object> sink = object(json.get("sink"), "sink");
        List<PropagationStep> path = new ArrayList<>();
        for (Object step : list(json, "propagationPath")) {
            Map<String, Object> fields = object(step, "propagationPath");
            path.add(new PropagationStep(text(fields, "operation"), location(fields.get("location"))));
        }
        return new TaintEvent(
            SensitiveType.valueOf(text(json, "dataType")),
            text(json, "maskedValue"),
            new Origin(Origin.Kind.valueOf(text(origin, "kind")), text(origin, "identifier"),
                location(origin.get("location"))),
            path,
            new SinkRef(text(sink, "sinkId"), SinkType.valueOf(text(sink, "type")), location(sink.get("callSite"))),
            Severity.valueOf(text(json, "severity")),
            Instant.parse(text(json, "timestamp")));
    }

    private static CodeLocation location(Object value) {
        Map<String, Object> json = object(value, "location");
        Object file = json.get("fileName");
        return new CodeLocation(text(json, "className"), text(json, "methodName"),
            file == null ? null : file.toString(), (int) number(json, "lineNumber"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value, String name) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        throw new IllegalArgumentException("esperava objeto em " + name);
    }

    private static List<?> list(Map<String, Object> json, String field) {
        if (json.get(field) instanceof List<?> list) {
            return list;
        }
        throw new IllegalArgumentException("esperava array em " + field);
    }

    private static String text(Map<String, Object> json, String field) {
        if (json.get(field) instanceof String text) {
            return text;
        }
        throw new IllegalArgumentException("esperava texto em " + field);
    }

    private static long number(Map<String, Object> json, String field) {
        if (json.get(field) instanceof Long number) {
            return number;
        }
        throw new IllegalArgumentException("esperava inteiro em " + field);
    }
}
