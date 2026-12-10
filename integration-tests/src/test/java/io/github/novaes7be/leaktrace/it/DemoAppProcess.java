package io.github.novaes7be.leaktrace.it;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * O {@code demo-app} real numa JVM filha, opcionalmente com {@code -javaagent}. Porta livre,
 * stdout (log da aplicação) e stderr (reporter do agente) em arquivos. {@link #close()} encerra
 * com SIGTERM, para os hooks de shutdown imprimirem o resumo.
 */
final class DemoAppProcess implements AutoCloseable {

    private static final Duration STARTUP = Duration.ofSeconds(90);

    private final Process process;
    private final Path stdout;
    private final Path stderr;
    private final Path report;
    private final int port;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private DemoAppProcess(Process process, Path stdout, Path stderr, Path report, int port) {
        this.process = process;
        this.stdout = stdout;
        this.stderr = stderr;
        this.report = report;
        this.port = port;
    }

    /** @param agentArgs {@code null} sem agente; {@code ""} com agente e argumentos padrão */
    static DemoAppProcess start(Path workDir, String agentArgs) throws Exception {
        return start(workDir, agentArgs, new String[0]);
    }

    /** @param appArgs argumentos do Spring Boot, ex.: {@code --leaktrace.alert-only=true} */
    static DemoAppProcess start(Path workDir, String agentArgs, String... appArgs) throws Exception {
        int port = freePort();
        Path out = Files.createTempFile(workDir, "demo-out-", ".log");
        Path err = Files.createTempFile(workDir, "demo-err-", ".log");
        Path report = workDir.resolve("report-" + port + ".json");
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        if (agentArgs != null) {
            String agent = "-javaagent:" + System.getProperty("leaktrace.agent.jar");
            command.add(agentArgs.isEmpty() ? agent : agent + "=" + agentArgs);
            command.add("-Dleaktrace.report.json=" + report);
            command.add("-Dleaktrace.report.sarif=" + sarif(report));
        }
        command.addAll(List.of("-jar", System.getProperty("leaktrace.demo.jar"), "--server.port=" + port));
        command.addAll(List.of(appArgs));
        Process process = new ProcessBuilder(command).redirectOutput(out.toFile()).redirectError(err.toFile()).start();
        DemoAppProcess demo = new DemoAppProcess(process, out, err, report, port);
        demo.awaitStarted();
        return demo;
    }

    HttpResponse<String> postJson(String path, String json) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json))
            .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .timeout(Duration.ofSeconds(10))
            .GET()
            .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    String stdout() throws IOException {
        return Files.readString(stdout);
    }

    /** Relatório JSON gravado pelo agente no shutdown (existe depois do {@link #close()}). */
    Path report() {
        return report;
    }

    /** Relatório SARIF gravado pelo agente no shutdown. */
    Path sarif() {
        return sarif(report);
    }

    private static Path sarif(Path report) {
        return report.resolveSibling(report.getFileName().toString().replace(".json", ".sarif"));
    }

    String stderr() throws IOException {
        return Files.readString(stderr);
    }

    @Override
    public void close() throws Exception {
        process.destroy();
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor();
        }
    }

    private void awaitStarted() throws Exception {
        long deadline = System.nanoTime() + STARTUP.toNanos();
        while (System.nanoTime() < deadline) {
            if (stdout().contains("Started DemoApplication")) {
                return;
            }
            if (!process.isAlive()) {
                throw new IllegalStateException("demo terminou com código " + process.exitValue() + ":\n" + stderr());
            }
            Thread.sleep(200);
        }
        close();
        throw new IllegalStateException("demo não subiu em " + STARTUP + ":\n" + stderr());
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }
}
