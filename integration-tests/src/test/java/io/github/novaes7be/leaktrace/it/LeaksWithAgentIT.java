package io.github.novaes7be.leaktrace.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Vazamentos #1 (CPF no log) e #3 (senha na mensagem da exceção) do demo, com o agente real.
 * Valores sintéticos, iguais aos de {@code DemoData} (o IT não tem o demo no classpath).
 */
class LeaksWithAgentIT {

    private static final String CPF = "111.444.777-35";
    private static final String MASKED_CPF = "***.***.***-35";
    private static final String WRONG_PASSWORD = "senha-errada-0000";
    private static final String CUSTOMER = "{\"name\":\"Ana\",\"cpf\":\"" + CPF + "\"}";
    private static final String LOGIN = "{\"username\":\"demo\",\"password\":\"" + WRONG_PASSWORD + "\"}";

    @TempDir
    Path dir;

    @Test
    void withoutAgentBothLeaksHappen() throws Exception {
        String stdout;
        String body;
        try (DemoAppProcess demo = DemoAppProcess.start(dir, null)) {
            assertEquals(201, demo.postJson("/api/customers", CUSTOMER).statusCode());
            body = demo.postJson("/api/login", LOGIN).body();
            stdout = demo.stdout();
        }
        assertTrue(stdout.contains("cpf=" + CPF), "o demo deveria vazar o CPF sem o agente");
        assertTrue(body.contains("senha=" + WRONG_PASSWORD), "o demo deveria vazar a senha sem o agente");
    }

    @Test
    void maskModeRemovesValuesAndReportsEvents() throws Exception {
        String stdout;
        String body;
        int status;
        DemoAppProcess demo = DemoAppProcess.start(dir, "");
        try (demo) {
            assertEquals(201, demo.postJson("/api/customers", CUSTOMER).statusCode());
            HttpResponse<String> login = demo.postJson("/api/login", LOGIN);
            status = login.statusCode();
            body = login.body();
            stdout = demo.stdout();
        }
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
        assertTrue(stderr.contains("Resumo: 2 achados"), stderr);
        assertFalse(stderr.contains(CPF) || stderr.contains(WRONG_PASSWORD), "valor real na saída do agente");
    }

    @Test
    void alertOnlyKeepsOutputButReportsEvents() throws Exception {
        String stdout;
        String body;
        DemoAppProcess demo = DemoAppProcess.start(dir, "alertOnly=true");
        try (demo) {
            demo.postJson("/api/customers", CUSTOMER);
            body = demo.postJson("/api/login", LOGIN).body();
            stdout = demo.stdout();
        }
        String stderr = demo.stderr();

        assertTrue(stdout.contains("cpf=" + CPF));
        assertTrue(body.contains("senha=" + WRONG_PASSWORD));
        assertTrue(stderr.contains("Resumo: 2 achados"), stderr);
        assertFalse(stderr.contains(CPF) || stderr.contains(WRONG_PASSWORD), "valor real na saída do agente");
    }
}
