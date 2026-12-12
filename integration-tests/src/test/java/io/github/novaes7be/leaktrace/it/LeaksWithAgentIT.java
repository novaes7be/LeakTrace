package io.github.novaes7be.leaktrace.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.reporter.json.Json;
import io.github.novaes7be.leaktrace.reporter.json.JsonReport;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Os vazamentos do demo com o agente real: #1 (CPF no log), #2 (token no JSON da resposta),
 * #3 (senha na mensagem da exceção), #4 (token em header), #5 (token no corpo escrito pelo Servlet) e
 * #6 (CPF sem anotação no log, achado só pela regra {@code br.cpf}).
 * Valores sintéticos, iguais aos de {@code DemoData} (o IT não tem o demo no classpath).
 */
class LeaksWithAgentIT {

    private static final String CPF = "111.444.777-35";
    private static final String MASKED_CPF = "***.***.***-35";
    private static final String RULE_CPF = "52998224725";
    private static final String LOOKUP = "/api/customers/lookup?cpf=" + RULE_CPF;
    private static final String WRONG_PASSWORD = "senha-errada-0000";
    private static final String TOKEN = "lt_demo_tok_0000000000000000";
    private static final String CUSTOMER = "{\"name\":\"Ana\",\"cpf\":\"" + CPF + "\"}";
    private static final String LOGIN = "{\"username\":\"demo\",\"password\":\"" + WRONG_PASSWORD + "\"}";

    @TempDir
    Path dir;

    @Test
    void withoutAgentAllLeaksHappen() throws Exception {
        String body;
        String profile;
        HttpResponse<String> diagnostics;
        DemoAppProcess demo = DemoAppProcess.start(dir, null);
        try (demo) {
            assertEquals(201, demo.postJson("/api/customers", CUSTOMER).statusCode());
            body = demo.postJson("/api/login", LOGIN).body();
            profile = demo.get("/api/me").body();
            diagnostics = demo.get("/api/diagnostics");
            demo.get(LOOKUP);
        }
        String stdout = demo.stdout();
        assertTrue(stdout.contains("cpf=" + RULE_CPF), "o demo deveria vazar o CPF sem anotação sem o agente");
        assertTrue(profile.contains(TOKEN), "o demo deveria vazar o token sem o agente");
        assertEquals(TOKEN, diagnostics.headers().firstValue("X-Internal-Token").orElse(""), "header sem o agente");
        assertTrue(diagnostics.body().contains("token=" + TOKEN), "corpo Servlet sem o agente");
        assertTrue(stdout.contains("nome=Ana cpf=" + CPF), "o demo deveria vazar o CPF sem o agente");
        assertTrue(body.contains("senha=" + WRONG_PASSWORD), "o demo deveria vazar a senha sem o agente");
    }

    @Test
    @SuppressWarnings("unchecked")
    void maskModeRemovesAllLeaksAndReportsEvents() throws Exception {
        String body;
        String profile;
        HttpResponse<String> diagnostics;
        int status;
        DemoAppProcess demo = DemoAppProcess.start(dir, "");
        try (demo) {
            assertEquals(201, demo.postJson("/api/customers", CUSTOMER).statusCode());
            HttpResponse<String> login = demo.postJson("/api/login", LOGIN);
            status = login.statusCode();
            body = login.body();
            HttpResponse<String> me = demo.get("/api/me");
            assertEquals(200, me.statusCode());
            profile = me.body();
            diagnostics = demo.get("/api/diagnostics");
            assertEquals(200, demo.get(LOOKUP).statusCode());
        }
        String stdout = demo.stdout();
        String stderr = demo.stderr();

        assertFalse(stdout.contains(RULE_CPF), "CPF sem anotação no log da aplicação");
        assertTrue(stdout.contains("Consulta de cliente: cpf=***.***.***-25"), stdout);
        assertTrue(stderr.contains("HIGH CPF ***.***.***-25 em LOG log.slf4j"), stderr);
        assertTrue(stderr.contains("origem RULE br.cpf"), stderr);
        assertFalse(stdout.contains("Cliente cadastrado: nome=Ana cpf=" + CPF), "CPF real no log da aplicação");
        assertTrue(stdout.contains("Cliente cadastrado: nome=Ana cpf=" + MASKED_CPF), stdout);
        // @Ignore(types = CPF) na trilha de auditoria: linha intacta e nenhum evento a mais.
        assertTrue(stdout.contains("Auditoria: cadastro cpf=" + CPF), stdout);
        assertFalse(stderr.contains("AuditTrail"), stderr);
        assertEquals(401, status);
        assertFalse(body.contains(WRONG_PASSWORD), "senha real no corpo do 401");
        assertTrue(body.contains("senha=[PASSWORD]"), body);

        assertTrue(stderr.contains("HIGH CPF " + MASKED_CPF + " em LOG log.slf4j"), stderr);
        assertTrue(stderr.contains("demo.CustomerController#register"), stderr);
        assertTrue(stderr.contains("CRITICAL PASSWORD [PASSWORD] em EXCEPTION exception.message"), stderr);
        assertTrue(stderr.contains("demo.LoginController#login"), stderr);
        assertFalse(profile.contains(TOKEN), "token real no JSON de /api/me");
        assertTrue(profile.contains("\"internalToken\":\"[TOKEN]\""), profile);
        assertTrue(stderr.contains("CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.jackson"), stderr);
        assertEquals(200, diagnostics.statusCode());
        assertEquals("[TOKEN]", diagnostics.headers().firstValue("X-Internal-Token").orElse(""));
        assertFalse(diagnostics.body().contains(TOKEN), "token real no corpo Servlet");
        assertTrue(diagnostics.body().contains("token=[TOKEN]"), diagnostics.body());
        assertTrue(stderr.contains("CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.header"), stderr);
        assertTrue(stderr.contains("demo.DiagnosticsController#diagnostics"), stderr);
        assertTrue(stderr.contains("CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.servlet"), stderr);
        assertTrue(stderr.contains("Resumo: 6 achados"), stderr);

        String json = Files.readString(demo.report());
        assertFalse(json.contains(CPF) || json.contains(RULE_CPF) || json.contains(WRONG_PASSWORD)
            || json.contains(TOKEN), "valor real no JSON");
        List<TaintEvent> events = JsonReport.read(demo.report()).events();
        assertEquals(6, events.size());
        assertEquals(List.of("exception.message/[PASSWORD]", "http.header/[TOKEN]", "http.jackson/[TOKEN]",
                "http.servlet/[TOKEN]", "log.slf4j/***.***.***-25", "log.slf4j/" + MASKED_CPF),
            events.stream().map(e -> e.sink().sinkId() + "/" + e.maskedValue()).sorted().toList());

        String sarif = Files.readString(demo.sarif());
        assertFalse(sarif.contains(CPF) || sarif.contains(WRONG_PASSWORD) || sarif.contains(TOKEN),
            "valor real no SARIF");
        Map<String, Object> run = (Map<String, Object>) ((List<Object>) ((Map<String, Object>) Json.parse(sarif))
            .get("runs")).get(0);
        List<Map<String, Object>> results = (List<Map<String, Object>>) run.get("results");
        assertEquals(List.of("CPF", "PASSWORD", "TOKEN", "TOKEN", "TOKEN", "br.cpf"),
            results.stream().map(r -> (String) r.get("ruleId")).sorted().toList());
        assertTrue(sarif.contains("\"uri\": \"io/github/novaes7be/leaktrace/demo/CustomerController.java\""), sarif);
        assertFalse(stderr.contains(CPF) || stderr.contains(RULE_CPF) || stderr.contains(WRONG_PASSWORD)
            || stderr.contains(TOKEN), "valor real na saída do agente");
    }

    @Test
    void alertOnlyKeepsOutputButReportsEvents() throws Exception {
        String body;
        String profile;
        HttpResponse<String> diagnostics;
        DemoAppProcess demo = DemoAppProcess.start(dir, "alertOnly=true");
        try (demo) {
            demo.postJson("/api/customers", CUSTOMER);
            body = demo.postJson("/api/login", LOGIN).body();
            profile = demo.get("/api/me").body();
            diagnostics = demo.get("/api/diagnostics");
        }
        String stdout = demo.stdout();
        String stderr = demo.stderr();

        assertTrue(stdout.contains("nome=Ana cpf=" + CPF), "alert-only não deve alterar o log");
        assertTrue(body.contains("senha=" + WRONG_PASSWORD), "alert-only não deve alterar o 401: " + body.length());
        assertTrue(profile.contains(TOKEN), "alert-only não deve alterar /api/me");
        assertEquals(TOKEN, diagnostics.headers().firstValue("X-Internal-Token").orElse(""), "alert-only no header");
        assertTrue(diagnostics.body().contains("token=" + TOKEN), "alert-only no corpo Servlet");
        // Sem máscara, o mesmo valor segue adiante e pode gerar eventos extras (a senha no JSON do 401,
        // o JSON do Jackson nos bytes do Servlet), conforme o GC. Não se exige o total.
        assertTrue(stderr.contains("HIGH CPF " + MASKED_CPF + " em LOG log.slf4j"), stderr);
        assertTrue(stderr.contains("CRITICAL PASSWORD [PASSWORD] em EXCEPTION exception.message"), stderr);
        assertTrue(stderr.contains("CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.jackson"), stderr);
        assertTrue(stderr.contains("CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.header"), stderr);
        assertTrue(stderr.contains("CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.servlet"), stderr);
        assertTrue(stderr.contains("Resumo: "), stderr);
        assertFalse(stderr.contains(CPF) || stderr.contains(WRONG_PASSWORD) || stderr.contains(TOKEN),
            "valor real na saída do agente");
    }
}
