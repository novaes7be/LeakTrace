package io.github.novaes7be.leaktrace.bench;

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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Carga no demo-app com e sem agente: {@value #REQUESTS} requisições por endpoint, {@value #CLIENTS}
 * clientes concorrentes, depois de {@value #WARMUP} de aquecimento em cada endpoint (todos aquecidos
 * antes de medir qualquer um). Rodadas alternadas (sem, com, sem, com...) em JVMs novas, com a ordem
 * dos endpoints invertida a cada rodada; o resultado é a mediana das rodadas.
 */
final class LoadTest {

    static final int REQUESTS = 10_000;
    static final int WARMUP = 15_000;
    static final int CLIENTS = 8;
    static final int ROUNDS = 5;
    private static final List<String> ENDPOINTS = List.of("/api/products", "/api/me");

    private LoadTest() {
    }

    record Stats(double p50, double p99, double throughput) {
    }

    static void run(Path agent, Path demo) throws Exception {
        int requests = Boolean.getBoolean("bench.quick") ? 2_000 : REQUESTS;
        List<List<Stats>> without = new ArrayList<>();
        List<List<Stats>> with = new ArrayList<>();
        for (int round = 0; round < ROUNDS; round++) {
            boolean reversed = round % 2 == 1;
            without.add(round(demo, null, requests, reversed));
            with.add(round(demo, agent, requests, reversed));
        }
        System.out.printf(Locale.ROOT, "%n### Carga no demo-app (%d requisições por endpoint, %d clientes, "
            + "mediana de %d rodadas)%n%n", requests, CLIENTS, ROUNDS);
        System.out.println("| Endpoint | p50 sem | p50 com | p99 sem | p99 com | Δ p99 | p99 sem (faixa) "
            + "| p99 com (faixa) | req/s sem | req/s com |");
        System.out.println("|----------|----:|----:|----:|----:|----:|----:|----:|----:|----:|");
        for (int i = 0; i < ENDPOINTS.size(); i++) {
            Stats base = median(without, i);
            Stats agentStats = median(with, i);
            System.out.printf(Locale.ROOT, "| `%s` | %.2f ms | %.2f ms | %.2f ms | %.2f ms | %+.1f%% | %s | %s "
                + "| %.0f | %.0f |%n", ENDPOINTS.get(i), base.p50, agentStats.p50, base.p99, agentStats.p99,
                (agentStats.p99 / base.p99 - 1) * 100, range(without, i), range(with, i), base.throughput,
                agentStats.throughput);
        }
    }

    private static String range(List<List<Stats>> rounds, int endpoint) {
        double[] p99 = rounds.stream().mapToDouble(r -> r.get(endpoint).p99).sorted().toArray();
        return String.format(Locale.ROOT, "%.2f–%.2f", p99[0], p99[p99.length - 1]);
    }

    private static Stats median(List<List<Stats>> rounds, int endpoint) {
        double[] p50 = rounds.stream().mapToDouble(r -> r.get(endpoint).p50).sorted().toArray();
        double[] p99 = rounds.stream().mapToDouble(r -> r.get(endpoint).p99).sorted().toArray();
        double[] tput = rounds.stream().mapToDouble(r -> r.get(endpoint).throughput).sorted().toArray();
        return new Stats(p50[p50.length / 2], p99[p99.length / 2], tput[tput.length / 2]);
    }

    private static List<Stats> round(Path demo, Path agent, int requests, boolean reversed) throws Exception {
        int port = freePort();
        Path out = Files.createTempFile("leaktrace-bench", ".log");
        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java")
            .toString(), "-Xmx512m"));
        if (agent != null) {
            command.add("-javaagent:" + agent);
            command.add("-Dleaktrace.report.json=off");
        }
        command.addAll(List.of("-jar", demo.toString(), "--server.port=" + port, "--logging.level.root=WARN",
            "--logging.level.io.github.novaes7be=INFO"));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(out.toFile()).start();
        try {
            awaitStarted(out, process);
            HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5)).build();
            for (String endpoint : ENDPOINTS) {
                load(http, URI.create("http://localhost:" + port + endpoint), WARMUP);
            }
            Stats[] stats = new Stats[ENDPOINTS.size()];
            for (int k = 0; k < ENDPOINTS.size(); k++) {
                int i = reversed ? ENDPOINTS.size() - 1 - k : k;
                stats[i] = load(http, URI.create("http://localhost:" + port + ENDPOINTS.get(i)), requests);
            }
            return List.of(stats);
        } finally {
            process.destroy();
            process.waitFor();
            Files.deleteIfExists(out);
        }
    }

    private static Stats load(HttpClient http, URI uri, int requests) throws Exception {
        long[] latencies = new long[requests];
        AtomicInteger next = new AtomicInteger();
        HttpRequest request = HttpRequest.newBuilder(uri).GET().build();
        long start = System.nanoTime();
        ExecutorService pool = Executors.newFixedThreadPool(CLIENTS);
        try {
            List<Future<?>> workers = new ArrayList<>();
            for (int c = 0; c < CLIENTS; c++) {
                workers.add(pool.submit(() -> {
                    for (int i = next.getAndIncrement(); i < requests; i = next.getAndIncrement()) {
                        long t0 = System.nanoTime();
                        HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
                        latencies[i] = System.nanoTime() - t0;
                        if (response.statusCode() != 200) {
                            throw new IllegalStateException(uri + " -> " + response.statusCode());
                        }
                    }
                    return null;
                }));
            }
            for (Future<?> worker : workers) {
                worker.get();
            }
        } finally {
            pool.shutdownNow();
        }
        double seconds = (System.nanoTime() - start) / 1e9;
        Arrays.sort(latencies);
        return new Stats(latencies[requests / 2] / 1e6, latencies[(int) (requests * 0.99)] / 1e6, requests / seconds);
    }

    private static void awaitStarted(Path out, Process process) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        while (System.nanoTime() < deadline) {
            if (Files.readString(out).contains("Started DemoApplication")) {
                return;
            }
            if (!process.isAlive()) {
                throw new IllegalStateException("demo não subiu:\n" + Files.readString(out));
            }
            Thread.sleep(200);
        }
        throw new IllegalStateException("demo não subiu em 90 s");
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
