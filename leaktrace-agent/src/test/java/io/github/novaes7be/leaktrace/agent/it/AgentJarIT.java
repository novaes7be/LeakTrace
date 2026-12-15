package io.github.novaes7be.leaktrace.agent.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.reporter.json.JsonReport;
import io.github.novaes7be.leaktrace.reporter.json.JsonReporter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Verifica os jars montados e o comportamento do agente numa JVM filha. */
class AgentJarIT {

    private static final String BASE = "io/github/novaes7be/leaktrace/";
    private static final String LEAK_MAIN = "io.github.novaes7be.leaktrace.testapp.LeakMain";
    private static final List<String> BOOTSTRAP_PACKAGES = List.of(
        BASE + "annotations/", BASE + "core/", BASE + "engine/", BASE + "agent/bridge/");

    private final Path agentJar = Path.of(System.getProperty("leaktrace.agent.jar"));
    private final Path bootstrapJar = Path.of(System.getProperty("leaktrace.bootstrap.jar"));
    private final String testClasses = System.getProperty("leaktrace.test.classes");

    @TempDir
    Path dir;

    @Test
    void agentJarHasOnlyRelocatedClassesAndNoBootstrapCopies() throws IOException {
        try (JarFile jar = new JarFile(agentJar.toFile())) {
            List<String> classes = jar.stream().map(ZipEntry::getName).filter(n -> n.endsWith(".class"))
                .map(n -> n.replaceFirst("^META-INF/versions/\\d+/", "")).toList();
            assertTrue(classes.stream().allMatch(n -> n.startsWith(BASE)), "classe fora do pacote base");
            assertTrue(classes.stream().noneMatch(n -> BOOTSTRAP_PACKAGES.stream().anyMatch(n::startsWith)),
                "classe do bootstrap duplicada no jar do agente");
            assertTrue(classes.contains(BASE + "shaded/bytebuddy/ByteBuddy.class"));
            assertTrue(classes.contains(BASE + "agent/LeakTraceAgent.class"));
            assertNotNull(jar.getEntry("leaktrace-bootstrap.jar"));
            Attributes manifest = jar.getManifest().getMainAttributes();
            assertEquals("io.github.novaes7be.leaktrace.agent.LeakTraceAgent", manifest.getValue("Premain-Class"));
            assertEquals("true", manifest.getValue("Can-Retransform-Classes"));
        }
    }

    @Test
    void bootstrapJarHasOnlyTheFourPackages() throws IOException {
        try (JarFile jar = new JarFile(bootstrapJar.toFile())) {
            List<String> classes = jar.stream().map(ZipEntry::getName).filter(n -> n.endsWith(".class")).toList();
            assertTrue(classes.stream().allMatch(n -> BOOTSTRAP_PACKAGES.stream().anyMatch(n::startsWith)));
            assertTrue(classes.contains(BASE + "agent/bridge/LeakTraceBridge.class"));
            assertTrue(classes.contains(BASE + "engine/TaintEngine.class"));
        }
    }

    @Test
    void agentStartsInChildJvmAndPrintsSummaryOnExit() throws Exception {
        Run run = runChild("");
        assertEquals(0, run.exit, run.stderr);
        assertTrue(run.stderr.contains("Resumo: 0 achados"), run.stderr);
        assertFalse(run.stderr.contains("desativado"), run.stderr);
    }

    @Test
    void invalidArgumentsDisableAgentButApplicationRuns() throws Exception {
        Run run = runChild("=foo=bar");
        assertEquals(4, run.exit, run.stderr);
        assertTrue(run.stderr.contains("desativado"), run.stderr);
        assertFalse(Files.exists(run.report), "agente desativado não grava relatório");
    }

    @Test
    void passwordInExceptionMessageIsMaskedAndReported() throws Exception {
        Run run = runChild("", LEAK_MAIN);
        assertEquals(0, run.exit, run.stderr);
        assertTrue(run.stderr.contains("CRITICAL PASSWORD [PASSWORD] em EXCEPTION exception.message"), run.stderr);
        assertTrue(run.stderr.contains(LEAK_MAIN + "#main"), run.stderr);
        assertTrue(run.stderr.contains("Resumo: 1 achado"), run.stderr);
        assertFalse(run.stderr.contains("senha-teste-0000"), run.stderr);

        assertFalse(Files.readString(run.report).contains("senha-teste-0000"), "valor real no JSON");
        List<TaintEvent> events = JsonReport.read(run.report).events();
        assertEquals(1, events.size());
        assertEquals(SensitiveType.PASSWORD, events.get(0).dataType());
        assertEquals("[PASSWORD]", events.get(0).maskedValue());
        assertEquals(SinkType.EXCEPTION, events.get(0).sink().type());
        assertEquals(LEAK_MAIN, events.get(0).sink().callSite().className());
    }

    @Test
    void alertOnlyKeepsMessageButReports() throws Exception {
        Run run = runChild("=alertOnly=true", LEAK_MAIN, "alert");
        assertEquals(0, run.exit, run.stderr);
        assertTrue(run.stderr.contains("Resumo: 1 achado"), run.stderr);
    }

    @Test
    void yamlFileConfiguresTheRelocatedReader() throws Exception {
        Path config = dir.resolve("leaktrace-allow.yml");
        Files.writeString(config, """
            leaktrace:
              allowlist:
                - location-pattern: %s#main
                  reason: teste do leitor YAML no jar
            """.formatted(LEAK_MAIN));

        Run run = runChild("=config=" + config, LEAK_MAIN);

        assertEquals(0, run.exit, run.stderr);
        assertTrue(run.stderr.contains("Resumo: 0 achados"), run.stderr);
        assertFalse(run.stderr.contains("desativado") || run.stderr.contains("inválida"), run.stderr);
    }

    @Test
    void invalidYamlWarnsAndKeepsTheAgentOn() throws Exception {
        Path config = dir.resolve("leaktrace-bad.yml");
        Files.writeString(config, "leaktrace: [");

        Run run = runChild("=config=" + config, LEAK_MAIN);

        assertEquals(0, run.exit, run.stderr);
        assertTrue(run.stderr.contains("configuração inválida"), run.stderr);
        assertTrue(run.stderr.contains("Resumo: 1 achado"), run.stderr);
    }

    private Run runChild(String agentArgs) throws Exception {
        return runChild(agentArgs, ChildMain.class.getName());
    }

    private Run runChild(String agentArgs, String mainClass, String... appArgs) throws Exception {
        Path err = dir.resolve("stderr-" + System.nanoTime() + ".txt");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        List<String> command = new java.util.ArrayList<>(List.of(java, "-javaagent:" + agentJar + agentArgs,
            "-cp", testClasses, mainClass));
        command.addAll(List.of(appArgs));
        Path workDir = Files.createTempDirectory(dir, "child-");
        Process process = new ProcessBuilder(command)
            .directory(workDir.toFile())
            .redirectError(err.toFile())
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start();
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "JVM filha não terminou");
        return new Run(process.exitValue(), Files.readString(err), workDir.resolve(JsonReporter.DEFAULT_FILE));
    }

    /** @param report relatório JSON no diretório da JVM filha (caminho padrão) */
    private record Run(int exit, String stderr, Path report) {
    }
}
