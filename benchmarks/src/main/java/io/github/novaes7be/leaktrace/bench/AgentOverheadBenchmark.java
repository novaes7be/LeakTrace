package io.github.novaes7be.leaktrace.bench;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Mesmo código com e sem {@code -javaagent} (o {@link Main} roda as duas vezes). O logger é o
 * NOP do SLF4J: a diferença é só o custo do agente. Chamadas sem dado sensível, o caso comum, com
 * {@value #LIVE} clientes anotados vivos (com o agente, 1000 valores marcados no motor).
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
public class AgentOverheadBenchmark {

    private static final Logger LOG = LoggerFactory.getLogger(AgentOverheadBenchmark.class);
    static final int LIVE = 1000;
    private static final char[] CPF = "111.444.777-35".toCharArray();

    private final List<BenchCustomer> live = new ArrayList<>();
    private final String longMessage =
        "pedido 98231 itens=[caderno, caneta azul, mochila] total=165.40 cliente=Ana ".repeat(12);

    private int counter;
    private final String left = "pedido-";
    private final String right = "98231";

    @Setup
    public void setUp() {
        for (int i = 0; i < LIVE; i++) {
            live.add(new BenchCustomer("cliente" + i, String.format("%03d.%03d.%03d-%02d", i, i, i, i % 100)));
        }
    }

    /** Sink LOG sem dado sensível: o advice inspeciona e deixa passar. */
    @Benchmark
    public int logClean() {
        LOG.info("pedido {} status {}", counter++, "ok");
        return counter;
    }

    /** Sink LOG com uma mensagem de ~1 KB sem dado sensível. */
    @Benchmark
    public int logCleanLong() {
        LOG.info("{}", longMessage);
        return live.size();
    }

    /** Propagação: {@code String#concat} não é instrumentado (busca por conteúdo, ADR-004). */
    @Benchmark
    public String concat() {
        return left.concat(right);
    }

    /** Propagação: {@code StringBuilder#append} não é instrumentado. */
    @Benchmark
    public String append() {
        return new StringBuilder(32).append(left).append(right).append(counter++).toString();
    }

    /** Fonte: construir um record com {@code @Sensitive} marca o valor no motor. */
    @Benchmark
    public String sensitiveSource() {
        return new BenchCustomer("Ana", new String(CPF)).cpf();
    }
}
