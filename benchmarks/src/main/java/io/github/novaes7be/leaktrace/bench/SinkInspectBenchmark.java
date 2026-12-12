package io.github.novaes7be.leaktrace.bench;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkInvocation;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkPolicy;
import io.github.novaes7be.leaktrace.engine.TaintEngine;
import io.github.novaes7be.leaktrace.rules.CardRule;
import io.github.novaes7be.leaktrace.rules.CnpjRule;
import io.github.novaes7be.leaktrace.rules.CpfRule;
import io.github.novaes7be.leaktrace.sinks.Slf4jLogSink;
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

/**
 * Custo da inspeção de uma chamada de log, sem agente: motor real com {@value #LIVE} valores marcados
 * vivos, regras reais (CPF, CNPJ, cartão) e o sink SLF4J. É o trabalho que o advice faz por chamada.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
public class SinkInspectBenchmark {

    static final int LIVE = 1000;
    private static final String CPF = "111.444.777-35";

    private final Slf4jLogSink sink = new Slf4jLogSink();
    private final FakeSinkPolicy policy =
        FakeSinkPolicy.defaults().withRules(new CpfRule(), new CnpjRule(), new CardRule());
    private final List<String> live = new ArrayList<>();
    private TaintEngine engine;
    private String tainted;
    private String longClean;

    @Setup
    public void setUp() {
        engine = new TaintEngine();
        TaintInfo info = new TaintInfo(SensitiveType.TOKEN, Action.MASK,
            new Origin(Origin.Kind.ANNOTATION, "bench.Live#token", CodeLocation.UNKNOWN), List.of());
        for (int i = 0; i < LIVE; i++) {
            String value = "tok_" + i + "_abcdefghijklmnop";
            live.add(value);
            engine.mark(value, info);
        }
        tainted = new String(CPF);
        engine.mark(tainted, new TaintInfo(SensitiveType.CPF, Action.MASK,
            new Origin(Origin.Kind.ANNOTATION, "bench.Customer#cpf", CodeLocation.UNKNOWN), List.of()));
        longClean = "pedido 98231 itens=[caderno, caneta azul, mochila] total=165.40 cliente=Ana ".repeat(12);
    }

    @Benchmark
    public SinkOutcome cleanShort() {
        return sink.inspect(FakeSinkInvocation.of(engine, policy, "pedido {} status {}", "98231", "ok"));
    }

    @Benchmark
    public SinkOutcome cleanLong() {
        return sink.inspect(FakeSinkInvocation.of(engine, policy, "{}", longClean));
    }

    @Benchmark
    public SinkOutcome taintedByIdentity() {
        return sink.inspect(FakeSinkInvocation.of(engine, policy, "cpf={}", tainted));
    }

    @Benchmark
    public SinkOutcome taintedByContent() {
        return sink.inspect(FakeSinkInvocation.of(engine, policy, "Cliente cadastrado: cpf=" + tainted));
    }

    @Benchmark
    public SinkOutcome ruleOnly() {
        return sink.inspect(FakeSinkInvocation.of(engine, policy, "Consulta: cpf={}", "52998224725"));
    }
}
