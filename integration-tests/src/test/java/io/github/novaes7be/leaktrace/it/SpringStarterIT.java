package io.github.novaes7be.leaktrace.it;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Propriedades {@code leaktrace.*} do Spring chegando ao agente pelo starter (demo usa o starter). */
class SpringStarterIT {

    private static final String CPF = "111.444.777-35";
    private static final String TOKEN = "lt_demo_tok_0000000000000000";
    private static final String CUSTOMER = "{\"name\":\"Ana\",\"cpf\":\"" + CPF + "\"}";

    @TempDir
    Path dir;

    @Test
    void springPropertiesReconfigureTheAgent() throws Exception {
        String profile;
        DemoAppProcess demo = DemoAppProcess.start(dir, "",
            "--leaktrace.alert-only=true",
            "--leaktrace.allowlist[0].location-pattern=*.CustomerController#register",
            "--leaktrace.allowlist[0].reason=teste de integração");
        try (demo) {
            demo.postJson("/api/customers", CUSTOMER);
            profile = demo.get("/api/me").body();
        }
        String stdout = demo.stdout();
        String stderr = demo.stderr();

        assertTrue(stdout.contains("configuração do Spring aplicada ao agente"), stdout);
        assertTrue(profile.contains(TOKEN), "alert-only do Spring deveria deixar o valor passar");
        assertTrue(stderr.contains("CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.jackson"), stderr);
        assertFalse(stderr.contains("em LOG log.slf4j"), "allowlist do Spring deveria suprimir o evento do CPF");
        assertFalse(stderr.contains(CPF) || stderr.contains(TOKEN), "valor real na saída do agente");
    }

    @Test
    void explicitAgentArgumentWinsOverSpringProperty() throws Exception {
        String profile;
        DemoAppProcess demo = DemoAppProcess.start(dir, "alertOnly=false", "--leaktrace.alert-only=true");
        try (demo) {
            profile = demo.get("/api/me").body();
        }

        assertFalse(profile.contains(TOKEN), "argumento explícito do agente deveria manter a máscara");
        assertTrue(profile.contains("[TOKEN]"), profile);
    }
}
