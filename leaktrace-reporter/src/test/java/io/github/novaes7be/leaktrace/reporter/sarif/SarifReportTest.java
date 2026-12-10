package io.github.novaes7be.leaktrace.reporter.sarif;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.PropagationStep;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.event.SinkRef;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.testing.FakeRule;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import io.github.novaes7be.leaktrace.reporter.json.Json;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SarifReportTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final CodeLocation SITE =
        new CodeLocation("io.x.demo.Controller", "register", "Controller.java", 22);
    private static JsonSchema schema;

    @BeforeAll
    static void loadSchema() throws Exception {
        try (InputStream in = SarifReportTest.class.getResourceAsStream("/sarif/sarif-schema-2.1.0.json")) {
            schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V4).getSchema(in);
        }
    }

    static TaintEvent event(SensitiveType type, String masked, CodeLocation site, Severity severity) {
        return new TaintEvent(type, masked,
            new Origin(Origin.Kind.ANNOTATION, "io.x.demo.Customer#cpf", TestData.CALL_SITE), List.of(),
            new SinkRef("log.slf4j", SinkType.LOG, site), severity, NOW);
    }

    static List<TaintEvent> sample() {
        CodeLocation noFile = new CodeLocation("Gen$$Proxy", "lambda$0", null, -1);
        TaintEvent viaRule = new TaintEvent(SensitiveType.CREDIT_CARD, "**** 1111 \"aspas\" é",
            new Origin(Origin.Kind.RULE, "card.pan", CodeLocation.UNKNOWN),
            List.of(new PropagationStep("String.concat", new CodeLocation("io.x.A$B", "m", "A.java", 7))),
            new SinkRef("http.servlet", SinkType.HTTP_RESPONSE, noFile), Severity.MEDIUM, NOW);
        return List.of(
            event(SensitiveType.CPF, "***.***.***-35", SITE, Severity.HIGH),
            event(SensitiveType.CPF, "***.***.***-99", SITE, Severity.HIGH),
            event(SensitiveType.PASSWORD, "[PASSWORD]", SITE, Severity.CRITICAL),
            event(SensitiveType.EMAIL, "[EMAIL]", SITE, Severity.LOW),
            viaRule);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> run(String sarif) {
        Map<String, Object> root = (Map<String, Object>) Json.parse(sarif);
        return (Map<String, Object>) ((List<Object>) root.get("runs")).get(0);
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> results(String sarif) {
        return (List<Map<String, Object>>) run(sarif).get("results");
    }

    private static void assertValid(String sarif) throws Exception {
        Set<ValidationMessage> errors = schema.validate(new ObjectMapper().readTree(sarif));
        assertTrue(errors.isEmpty(), errors + "\n" + sarif);
    }

    @Test
    void validAgainstOfficialSchema() throws Exception {
        assertValid(SarifReport.render(NOW, 7, sample()));
        assertValid(SarifReport.render(NOW, 0, List.of()));
    }

    @Test
    void schemaCheckRejectsBrokenSarif() throws Exception {
        String broken = SarifReport.render(NOW, 0, sample())
            .replace("\"version\": \"2.1.0\"", "\"version\": \"9\"")
            .replace("\"startLine\": 22", "\"startLine\": 0");

        assertTrue(schema.validate(new ObjectMapper().readTree(broken)).size() >= 2, "schema não pegou os erros");
    }

    @Test
    @SuppressWarnings("unchecked")
    void repeatedLeakBecomesOneResultWithOccurrences() {
        String sarif = SarifReport.render(NOW, 7, sample());
        List<Map<String, Object>> results = results(sarif);

        assertEquals(4, results.size());
        Map<String, Object> cpf = results.get(0);
        assertEquals("CPF", cpf.get("ruleId"));
        assertEquals(2L, ((Map<String, Object>) cpf.get("properties")).get("occurrences"));
        assertTrue(((Map<String, Object>) cpf.get("message")).get("text").toString()
            .contains("CPF (***.***.***-35) chega a LOG (log.slf4j) em io.x.demo.Controller#register"));
        assertEquals(Map.of("dropped", 7L, "events", 5L), run(sarif).get("properties"));
    }

    @Test
    void fingerprintIgnoresValueAndLineButNotPlace() {
        TaintEvent base = event(SensitiveType.CPF, "***.***.***-35", SITE, Severity.HIGH);
        TaintEvent otherValueAndLine = event(SensitiveType.CPF, "***.***.***-00",
            new CodeLocation(SITE.className(), SITE.methodName(), SITE.fileName(), 99), Severity.HIGH);
        TaintEvent otherMethod = event(SensitiveType.CPF, "***.***.***-35",
            new CodeLocation(SITE.className(), "update", SITE.fileName(), 22), Severity.HIGH);

        assertEquals(SarifReport.fingerprint(base), SarifReport.fingerprint(otherValueAndLine));
        assertNotEquals(SarifReport.fingerprint(base), SarifReport.fingerprint(otherMethod));
        assertEquals(64, SarifReport.fingerprint(base).length());
    }

    @Test
    @SuppressWarnings("unchecked")
    void rulesLevelsAndSecuritySeverityFollowAdr003() {
        String sarif = SarifReport.render(NOW, 0, sample());
        Map<String, Object> driver = (Map<String, Object>) ((Map<String, Object>) run(sarif).get("tool")).get("driver");
        List<Map<String, Object>> rules = (List<Map<String, Object>>) driver.get("rules");

        assertEquals(List.of("CPF", "PASSWORD", "EMAIL", "card.pan"), rules.stream().map(r -> r.get("id")).toList());
        assertEquals(List.of("error", "error", "note", "warning"),
            results(sarif).stream().map(r -> r.get("level")).toList());
        assertEquals(List.of(0L, 1L, 2L, 3L), results(sarif).stream().map(r -> r.get("ruleIndex")).toList());
        Map<String, Object> password = (Map<String, Object>) rules.get(1).get("properties");
        assertEquals("9.5", password.get("security-severity"));
        assertEquals("note", SarifReport.level(Severity.LOW));
        assertEquals("warning", SarifReport.level(Severity.MEDIUM));
        assertEquals("3.0", SarifReport.securitySeverity(Severity.LOW));
        assertEquals("5.0", SarifReport.securitySeverity(Severity.MEDIUM));
        assertEquals("8.0", SarifReport.securitySeverity(Severity.HIGH));
    }

    @Test
    @SuppressWarnings("unchecked")
    void locationsAndCodeFlows() {
        List<Map<String, Object>> results = results(SarifReport.render(NOW, 0, sample()));

        Map<String, Object> location = ((List<Map<String, Object>>) results.get(0).get("locations")).get(0);
        Map<String, Object> physical = (Map<String, Object>) location.get("physicalLocation");
        assertEquals(Map.of("uri", "io/x/demo/Controller.java"), physical.get("artifactLocation"));
        assertEquals(Map.of("startLine", 22L), physical.get("region"));

        Map<String, Object> flow = ((List<Map<String, Object>>) results.get(0).get("codeFlows")).get(0);
        List<Object> steps = (List<Object>) ((List<Map<String, Object>>) flow.get("threadFlows")).get(0)
            .get("locations");
        assertEquals(2, steps.size(), "origem + sink");

        Map<String, Object> viaRule = results.get(3);
        Map<String, Object> noFile = ((List<Map<String, Object>>) viaRule.get("locations")).get(0);
        assertNull(noFile.get("physicalLocation"));
        Map<String, Object> ruleFlow = ((List<Map<String, Object>>) viaRule.get("codeFlows")).get(0);
        List<Object> ruleSteps = (List<Object>) ((List<Map<String, Object>>) ruleFlow.get("threadFlows")).get(0)
            .get("locations");
        assertEquals(2, ruleSteps.size(), "origem desconhecida fica de fora: propagação + sink");

        assertEquals("io/x/A.java", SarifReport.uri(new CodeLocation("io.x.A$B", "m", "A.java", 1)));
        assertEquals("A.java", SarifReport.uri(new CodeLocation("A", "m", "A.java", 1)));
        assertNull(SarifReport.uri(new CodeLocation("io.x.A", "m", " ", 1)));
    }

    @Test
    void annotationOriginWithoutLocationIsDerivedFromItsName() {
        assertEquals(new CodeLocation("io.x.Login$Request", "password", "Login.java", -1),
            SarifReport.originLocation(new Origin(Origin.Kind.ANNOTATION, "io.x.Login$Request#password",
                CodeLocation.UNKNOWN)));
        assertEquals(new CodeLocation("Top", "f", "Top.java", -1),
            SarifReport.originLocation(new Origin(Origin.Kind.ANNOTATION, "Top#f", CodeLocation.UNKNOWN)));
        assertEquals(TestData.CALL_SITE,
            SarifReport.originLocation(new Origin(Origin.Kind.ANNOTATION, "a.B#c", TestData.CALL_SITE)));
        assertNull(SarifReport.originLocation(new Origin(Origin.Kind.ANNOTATION, "semMembro", CodeLocation.UNKNOWN)));
        assertNull(SarifReport.originLocation(new Origin(Origin.Kind.RULE, "a.B#c", CodeLocation.UNKNOWN)));
    }

    @Test
    void onlyMaskedValuesAndNoSnippet() {
        TaintEvent marked = event(SensitiveType.TOKEN, "[TOKEN]", SITE, Severity.CRITICAL);
        String sarif = SarifReport.render(NOW, 0, List.of(marked, TestData.event()));

        assertFalse(sarif.contains(FakeRule.DEFAULT_MARKER));
        assertFalse(sarif.contains("snippet"));
        assertTrue(sarif.chars().allMatch(c -> c >= 0x20 && c < 0x7f || c == '\n'));
    }
}
