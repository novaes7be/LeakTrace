package io.github.novaes7be.leaktrace.agent.bridge;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkPolicy;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.engine.TaintEngine;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Pontos de entrada estáticos chamados pelo código que o agente insere nas classes da aplicação
 * e do JDK.
 *
 * <p>Regras: nenhum método lança exceção (erros viram contador); antes do {@link #install} tudo é
 * no-op; uma trava por thread impede que o agente reaja ao próprio log ou exceção.
 */
public final class LeakTraceBridge {

    private static final AtomicLong ERRORS = new AtomicLong();
    private static final ThreadLocal<int[]> DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<int[]> SINK_DEPTH = new ThreadLocal<>();
    private static volatile State state;
    private static volatile Consumer<LeakTraceConfig> reconfigurer;

    private LeakTraceBridge() {
    }

    /** Liga a ponte. Chamado uma vez pelo premain. */
    public static void install(TaintEngine engine, List<Sink> sinks, SinkPolicy policy,
                               Consumer<List<TaintEvent>> events) {
        state = new State(Objects.requireNonNull(engine), List.copyOf(sinks), Objects.requireNonNull(policy),
            Objects.requireNonNull(events));
    }

    /** Desliga a ponte. Uso interno e em testes. */
    public static void uninstall() {
        state = null;
        reconfigurer = null;
    }

    /** Registra quem aplica uma configuração nova (o agente, no premain). */
    public static void onReconfigure(Consumer<LeakTraceConfig> action) {
        reconfigurer = action;
    }

    /**
     * Aplica uma configuração vinda de fora do agente (o starter Spring Boot chama por reflexão).
     * Nunca lança.
     *
     * @return {@code true} se aplicada; {@code false} sem agente ativo ou em caso de erro
     */
    public static boolean reconfigure(LeakTraceConfig config) {
        Consumer<LeakTraceConfig> action = reconfigurer;
        if (state == null || action == null || config == null) {
            return false;
        }
        try {
            action.accept(config);
            return true;
        } catch (Throwable error) {
            ERRORS.incrementAndGet();
            return false;
        }
    }

    /** Política em uso, ou {@code null} sem agente ativo. */
    public static SinkPolicy currentPolicy() {
        State current = state;
        return current == null ? null : current.policy;
    }

    /** Troca a política mantendo motor, sinks e pipeline; chamadas em curso terminam com a antiga. */
    public static void replacePolicy(SinkPolicy policy) {
        State current = state;
        if (current != null && policy != null) {
            state = new State(current.engine, current.sinks, policy, current.events);
        }
    }

    public static boolean isActive() {
        return state != null;
    }

    /** Erros internos engolidos desde o início da JVM. */
    public static long errorCount() {
        return ERRORS.get();
    }

    /**
     * Marca um valor vindo de fonte anotada.
     *
     * @param type   nome de {@link SensitiveType}
     * @param action nome de {@link Action}
     * @param origin identificador da fonte, ex.: {@code demo.Customer#cpf}
     */
    public static void mark(Object value, String type, String action, String origin) {
        State current = state;
        if (current == null || value == null || !enter()) {
            return;
        }
        try {
            current.engine.mark(value, new TaintInfo(SensitiveType.valueOf(type), Action.valueOf(action),
                new Origin(Origin.Kind.ANNOTATION, origin, CodeLocation.UNKNOWN), List.of()));
        } catch (Throwable error) {
            ERRORS.incrementAndGet();
        } finally {
            exit();
        }
    }

    /**
     * Eventos fora do {@code @Ignore} do call site. Se todos forem ignorados, a chamada segue sem
     * alteração e sem evento. Se só parte for, os outros são reportados e o desfecho da chamada
     * (máscara, bloqueio) vale para todos, porque um desfecho não se separa por tipo.
     */
    static List<TaintEvent> notIgnored(List<TaintEvent> events, CallSites.Site site) {
        if (site.ignored().isEmpty()) {
            return events;
        }
        return events.stream().filter(event -> !site.ignores(event.dataType())).toList();
    }

    /** Resposta de {@link #onSink} que manda pular a chamada (BLOCK). Comparar por identidade. */
    public static final Object[] BLOCKED = new Object[0];

    /**
     * Chamado na entrada de um método ou construtor interceptado.
     *
     * @param sink      índice do sink na lista instalada
     * @param point     índice do {@link InterceptionPoint} no sink
     * @param arguments argumentos da chamada (não são alterados)
     * @return {@code null} para seguir sem alteração, {@link #BLOCKED} para pular a chamada ou
     *         uma cópia dos argumentos com as substituições
     */
    public static Object[] onSink(int sink, int point, Object[] arguments) {
        State current = state;
        if (current == null || arguments == null || !current.engine.hasMarks() || !enter()) {
            return null;
        }
        try {
            Sink target = current.sinks.get(sink);
            InterceptionPoint interception = target.interceptionPoints().get(point);
            BridgeInvocation invocation = new BridgeInvocation(interception, arguments, current.engine,
                current.policy);
            SinkOutcome outcome = target.inspect(invocation);
            if (outcome.events().isEmpty()) {
                return null;
            }
            List<TaintEvent> events = notIgnored(outcome.events(), invocation.site());
            if (events.isEmpty()) {
                return null;
            }
            current.events.accept(events);
            if (outcome instanceof SinkOutcome.Block) {
                return BLOCKED;
            }
            if (outcome instanceof SinkOutcome.Replace replace) {
                Object[] copy = arguments.clone();
                for (Map.Entry<Integer, Object> entry : replace.replacements().entrySet()) {
                    copy[entry.getKey()] = entry.getValue();
                }
                return copy;
            }
            return null;
        } catch (Throwable error) {
            ERRORS.incrementAndGet();
            return null;
        } finally {
            exit();
        }
    }

    /**
     * Entra num método de sink. {@code false} se a thread já está dentro do mesmo sink: delegação
     * ({@code ResponseFacade} → {@code Response}, {@code print} → {@code write}) não é inspecionada
     * de novo, senão o mesmo dado geraria um evento por camada. Toda chamada deve ter um
     * {@link #exitSink} correspondente (advice de saída, inclusive com exceção).
     */
    public static boolean enterSink(int sink) {
        int[] depth = SINK_DEPTH.get();
        if (depth == null || depth.length <= sink) {
            int[] grown = new int[Math.max(sink + 1, 8)];
            if (depth != null) {
                System.arraycopy(depth, 0, grown, 0, depth.length);
            }
            depth = grown;
            SINK_DEPTH.set(depth);
        }
        return depth[sink]++ == 0;
    }

    /** Sai de um método de sink; nunca deixa o contador negativo. */
    public static void exitSink(int sink) {
        int[] depth = SINK_DEPTH.get();
        if (depth != null && sink < depth.length && depth[sink] > 0) {
            depth[sink]--;
        }
    }

    /** Estado instalado ou {@code null}. */
    static State state() {
        return state;
    }

    /** Registra um erro interno (advices, listener do ByteBuddy). */
    public static void recordError() {
        ERRORS.incrementAndGet();
    }

    /** Entra na seção do agente; {@code false} se a thread já está dentro dela. */
    static boolean enter() {
        int[] depth = DEPTH.get();
        if (depth == null) {
            depth = new int[1];
            DEPTH.set(depth);
        }
        if (depth[0] > 0) {
            return false;
        }
        depth[0]++;
        return true;
    }

    static void exit() {
        int[] depth = DEPTH.get();
        if (depth != null && depth[0] > 0) {
            depth[0]--;
        }
    }

    /** Componentes instalados. */
    static final class State {

        final TaintEngine engine;
        final List<Sink> sinks;
        final SinkPolicy policy;
        final Consumer<List<TaintEvent>> events;

        State(TaintEngine engine, List<Sink> sinks, SinkPolicy policy, Consumer<List<TaintEvent>> events) {
            this.engine = engine;
            this.sinks = sinks;
            this.policy = policy;
            this.events = events;
        }
    }
}
