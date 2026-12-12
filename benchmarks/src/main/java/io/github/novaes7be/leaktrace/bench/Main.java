package io.github.novaes7be.leaktrace.bench;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.ChainedOptionsBuilder;
import org.openjdk.jmh.runner.options.OptionsBuilder;

/**
 * Roda as medições e imprime tabelas em Markdown para docs/PERFORMANCE.md.
 *
 * <pre>
 * ./mvnw -q -pl benchmarks -am package -DskipTests
 * java -jar benchmarks/target/benchmarks.jar [jmh|load|all]
 * </pre>
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        String what = args.length > 0 ? args[0] : "all";
        Path jars = Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI())
            .getParent().resolve("bench-jars");
        Path agent = jars.resolve("leaktrace-agent.jar");
        if (!Files.isRegularFile(agent)) {
            throw new IllegalStateException("agente não encontrado: " + agent + " (rode o package do módulo)");
        }
        System.out.println("JVM: " + System.getProperty("java.vm.name") + " " + System.getProperty("java.version")
            + ", " + Runtime.getRuntime().availableProcessors() + " CPUs, " + System.getProperty("os.name") + " "
            + System.getProperty("os.arch"));
        if (what.equals("jmh") || what.equals("all")) {
            jmh(agent);
        }
        if (what.equals("load") || what.equals("all")) {
            LoadTest.run(agent, jars.resolve("demo-app.jar"));
        }
    }

    private static void jmh(Path agent) throws Exception {
        Map<String, Double> inspect = scores(run(SinkInspectBenchmark.class, null));
        System.out.println("\n### Inspeção no sink LOG (sem agente, ns/op)\n");
        System.out.println("| Caso | ns/op |\n|------|------:|");
        inspect.forEach((name, score) -> System.out.printf(Locale.ROOT, "| %s | %.1f |%n", name, score));

        Map<String, Double> without = scores(run(AgentOverheadBenchmark.class, null));
        Map<String, Double> with = scores(run(AgentOverheadBenchmark.class, agent));
        System.out.println("\n### Mesmo código com e sem agente (ns/op)\n");
        System.out.println("| Caso | sem agente | com agente | diferença |\n|------|-----:|-----:|-----:|");
        without.forEach((name, base) -> {
            double agentScore = with.getOrDefault(name, Double.NaN);
            System.out.printf(Locale.ROOT, "| %s | %.1f | %.1f | %+.1f |%n", name, base, agentScore,
                agentScore - base);
        });
    }

    private static Collection<RunResult> run(Class<?> benchmark, Path agent) throws Exception {
        ChainedOptionsBuilder options = new OptionsBuilder().include(benchmark.getSimpleName() + "\\.");
        if (Boolean.getBoolean("bench.quick")) {
            options.warmupIterations(1).measurementIterations(2);
        }
        List<String> jvm = new ArrayList<>(List.of("-Xmx1g"));
        if (agent != null) {
            jvm.add("-javaagent:" + agent);
            jvm.add("-Dleaktrace.report.json=off");
        }
        options.jvmArgsAppend(jvm.toArray(String[]::new));
        return new Runner(options.build()).run();
    }

    private static Map<String, Double> scores(Collection<RunResult> results) {
        Map<String, Double> scores = new TreeMap<>();
        for (RunResult result : results) {
            String label = result.getParams().getBenchmark();
            scores.put(label.substring(label.lastIndexOf('.') + 1), result.getPrimaryResult().getScore());
        }
        return scores;
    }
}
