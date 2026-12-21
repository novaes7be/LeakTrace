package io.github.novaes7be.leaktrace.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A aplicação traz o próprio ByteBuddy, em outra versão: sem conflito com o do agente (relocado). */
class OwnByteBuddyIT {

    @TempDir
    Path dir;

    @Test
    void appByteBuddyAndAgentCoexist() throws Exception {
        Path out = dir.resolve("stdout.txt");
        Path err = dir.resolve("stderr.txt");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        List<String> command = List.of(java, "-javaagent:" + System.getProperty("leaktrace.agent.jar"),
            "-Dleaktrace.report.json=off", "-cp", System.getProperty("java.class.path"),
            OwnByteBuddyApp.class.getName());
        Process process = new ProcessBuilder(command).directory(dir.toFile())
            .redirectOutput(out.toFile()).redirectError(err.toFile()).start();
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "JVM filha não terminou");
        String stdout = Files.readString(out);
        String stderr = Files.readString(err);

        assertEquals(0, process.exitValue(), stderr);
        assertTrue(stdout.contains("bytebuddy-app=gerado pelo app"), stdout);
        assertTrue(stdout.contains("byte-buddy-" + System.getProperty("app.bytebuddy.version") + ".jar"), stdout);
        assertTrue(stdout.contains("mensagem=falha token=[TOKEN]"), stdout + stderr);
        assertFalse(stdout.contains("tok-app-bb-0000") || stderr.contains("tok-app-bb-0000"), "valor real na saída");
        assertTrue(stderr.contains("Resumo: 1 achado"), stderr);
        assertFalse(stderr.contains("desativado"), stderr);
    }
}
