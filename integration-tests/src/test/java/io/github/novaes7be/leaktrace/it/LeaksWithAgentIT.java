package io.github.novaes7be.leaktrace.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Os três vazamentos do demo com o agente real: #1 (CPF no log), #2 (token no JSON da resposta)
 * e #3 (senha na mensagem da exceção).
 * Valores sintéticos, iguais aos de {@code DemoData} (o IT não tem o demo no classpath).
 */
class LeaksWithAgentIT {

    private static final String CPF = "111.444.777-35";
    private static final String MASKED_CPF = "***.***.***-35";
    private static final String WRONG_PASSWORD = "senha-errada-0000";
    private static final String TOKEN = "lt_demo_tok_0000000000000000";
    private static final String CUSTOMER = "{\"name\":\"Ana\",\"cpf\":\"" + CPF + "\"}";
    private static final String LOGIN = "{\"username\":\"demo\",\"password\":\"" + WRONG_PASSWORD + "\"}";

    @TempDir
    Path dir;

    @Test
    void withoutAgentAllThreeLeaksHappen() throws Exception {
        String body;
        String profile;
        DemoAppProcess demo = DemoAppProcess.start(dir, null);
        try (demo) {
            assertEquals(201, demo.postJson("/api/customers", CUSTOMER).statusCode());
            body = demo.postJson("/api/login", LOGIN).body();
            profile = demo.get("/api/me").body();
        }
        String stdout = demo.stdout();
        assertTrue(profile.contains(TOKEN), "o demo deveria vazar o token sem o agente");
        assertTrue(stdout.contains("cpf=" + CPF), "o demo deveria vazar o CPF sem o agente");
        assertTrue(body.contains("senha=" + WRONG_PASSWORD), "o demo deveria vazar a senha sem o agente");
    }

    @Test
    void maskModeRemovesAllThreeLeaksAndReportsEvents() throws Exception {
        String body;
        String profile;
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
        }
        String stdout = demo.stdout();
        String stderr = demo.stderr();

        assertFalse(stdout.contains(CPF), "CPF real no log da aplicação");
        assertTrue(stdout.contains("cpf=" + MASKED_CPF), stdout);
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
        assertTrue(stderr.contains("Resumo: 3 achados"), stderr);
        assertFalse(stderr.contains(CPF) || stderr.contains(WRONG_PASSWORD) || stderr.contains(TOKEN),
            "valor real na saída do agente");
    }

    @Test
    void alertOnlyKeepsOutputButReportsEvents() throws Exception {
        String body;
        String profile;
        DemoAppProcess demo = DemoAppProcess.start(dir, "alertOnly=true");
        try (demo) {
            demo.postJson("/api/customers", CUSTOMER);
            body = demo.postJson("/api/login", LOGIN).body();
            profile = demo.get("/api/me").body();
        }
        String stdout = demo.stdout();
        String stderr = demo.stderr();

        assertTrue(stdout.contains("cpf=" + CPF), "alert-only não deve alterar o log");
        assertTrue(body.contains("senha=" + WRONG_PASSWORD), "alert-only não deve alterar o 401: " + body.length());
        assertTrue(profile.contains(TOKEN), "alert-only não deve alterar /api/me");
        // Sem máscara, a senha também chega ao JSON do 401 e pode gerar um 4º evento (HTTP_RESPONSE),
        // detectado por conteúdo enquanto a string original não foi coletada. Não se exige o total.
        assertTrue(stderr.contains("HIGH CPF " + MASKED_CPF + " em LOG log.slf4j"), stderr);
        assertTrue(stderr.contains("CRITICAL PASSWORD [PASSWORD] em EXCEPTION exception.message"), stderr);
        assertTrue(stderr.contains("CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.jackson"), stderr);
        assertTrue(stderr.contains("Resumo: "), stderr);
        assertFalse(stderr.contains(CPF) || stderr.contains(WRONG_PASSWORD) || stderr.contains(TOKEN),
            "valor real na saída do agente");
    }
}
