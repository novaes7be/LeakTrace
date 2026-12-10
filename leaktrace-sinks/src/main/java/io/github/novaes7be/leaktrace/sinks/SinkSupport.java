package io.github.novaes7be.leaktrace.sinks;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.core.event.SinkRef;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.rule.Rule;
import io.github.novaes7be.leaktrace.core.sink.SinkInvocation;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkPolicy;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.taint.TaintedSpan;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Inspeção comum aos sinks: varre os argumentos de uma chamada, acha dados marcados e monta o
 * {@link SinkOutcome} conforme a política.
 *
 * <p>Cada argumento (e cada elemento, se for {@code Object[]} de varargs) é verificado:
 * <ol>
 *   <li>por identidade ({@code lookup}): o objeto inteiro é o dado marcado;</li>
 *   <li>por conteúdo ({@code findIn}), se for texto: valores marcados que perderam a identidade.</li>
 * </ol>
 * A 2ª linha de defesa por regras ({@code policy().rules()} varrendo o texto, backlog B4.2) entra
 * em {@link #contentEdits}.
 *
 * <p>Precedência entre achados de uma chamada: qualquer BLOCK bloqueia; senão MASK substitui só
 * os trechos com MASK; ALERT só reporta. Qualquer erro interno resulta em
 * {@link SinkOutcome#clean()}.
 */
public final class SinkSupport {

    private SinkSupport() {
    }

    /** Inspeciona os argumentos de {@code from} (inclusivo) a {@code to} (exclusivo, limitado ao total). */
    public static SinkOutcome inspect(SinkInvocation invocation, String sinkId, SinkType type, int from, int to) {
        try {
            Scan scan = new Scan(invocation, sinkId, type);
            Map<Integer, Object> replacements = new HashMap<>();
            for (int i = from, end = Math.min(to, invocation.argumentCount()); i < end; i++) {
                Object argument = invocation.argument(i);
                Object replaced = argument instanceof Object[] array ? scan.array(array) : scan.value(argument);
                if (replaced != null) {
                    replacements.put(i, replaced);
                }
            }
            if (scan.events.isEmpty()) {
                return SinkOutcome.clean();
            }
            if (scan.block) {
                return new SinkOutcome.Block(scan.events);
            }
            if (replacements.isEmpty()) {
                return new SinkOutcome.Proceed(scan.events);
            }
            return new SinkOutcome.Replace(scan.events, replacements);
        } catch (Throwable error) {
            return SinkOutcome.clean();
        }
    }

    /**
     * Inspeciona um trecho de texto escrito por um sink (corpo de resposta em pedaços, por exemplo).
     * {@code original} é o objeto do argumento, checado por identidade; {@code text} é o trecho
     * efetivamente escrito, checado por conteúdo. Num {@code Replace}, a chave 0 traz o trecho
     * mascarado ({@code String}); o sink traduz para os argumentos reais.
     */
    public static SinkOutcome inspectText(SinkInvocation invocation, String sinkId, SinkType type, Object original,
                                          CharSequence text) {
        try {
            Scan scan = new Scan(invocation, sinkId, type);
            String replaced = scan.text(original, text);
            if (scan.events.isEmpty()) {
                return SinkOutcome.clean();
            }
            if (scan.block) {
                return new SinkOutcome.Block(scan.events);
            }
            if (replaced == null) {
                return new SinkOutcome.Proceed(scan.events);
            }
            return new SinkOutcome.Replace(scan.events, Map.of(0, replaced));
        } catch (Throwable error) {
            return SinkOutcome.clean();
        }
    }

    /** Estado de uma inspeção; não sai deste método, então não segura objetos da aplicação. */
    private static final class Scan {

        private final SinkInvocation invocation;
        private final SinkPolicy policy;
        private final String sinkId;
        private final SinkType type;
        private SinkRef sink;
        private final Instant now = Instant.now();
        private final List<TaintEvent> events = new ArrayList<>();
        private boolean block;

        Scan(SinkInvocation invocation, String sinkId, SinkType type) {
            this.invocation = invocation;
            this.policy = invocation.policy();
            this.sinkId = sinkId;
            this.type = type;
        }

        /** Call site só é calculado quando há achado: no agente ele percorre a pilha. */
        private SinkRef sink() {
            if (sink == null) {
                sink = new SinkRef(sinkId, type, invocation.callSite());
            }
            return sink;
        }

        /** Substituto do array se algum elemento mudou; senão {@code null}. */
        Object[] array(Object[] array) {
            Object[] copy = null;
            for (int i = 0; i < array.length; i++) {
                Object replaced = value(array[i]);
                if (replaced != null) {
                    if (copy == null) {
                        copy = array.clone();
                    }
                    copy[i] = replaced;
                }
            }
            return copy;
        }

        /** Substituto do valor (máscara) se houver achado com MASK; senão {@code null}. */
        Object value(Object value) {
            if (value == null) {
                return null;
            }
            Optional<TaintInfo> whole = invocation.taint().lookup(value);
            if (whole.isPresent()) {
                String masked = Masker.mask(whole.get().type(), value, policy.rules());
                return record(whole.get(), masked) == Action.MASK ? masked : null;
            }
            if (value instanceof CharSequence text) {
                List<Masker.Edit> edits = contentEdits(text);
                return edits.isEmpty() ? null : Masker.apply(text, edits);
            }
            return null;
        }

        /** Trecho mascarado se houver achado com MASK; senão {@code null}. */
        String text(Object original, CharSequence text) {
            Optional<TaintInfo> whole = original == null ? Optional.empty() : invocation.taint().lookup(original);
            if (whole.isPresent()) {
                String masked = Masker.mask(whole.get().type(), text, policy.rules());
                return record(whole.get(), masked) == Action.MASK ? masked : null;
            }
            List<Masker.Edit> edits = contentEdits(text);
            return edits.isEmpty() ? null : Masker.apply(text, edits);
        }

        private List<Masker.Edit> contentEdits(CharSequence text) {
            List<TaintedSpan> spans = invocation.taint().findIn(text);
            if (spans.isEmpty()) {
                return List.of();
            }
            List<Rule> rules = policy.rules();
            List<Masker.Edit> edits = new ArrayList<>();
            for (TaintedSpan span : spans) {
                CharSequence found = text.subSequence(span.start(), span.end());
                String masked = Masker.mask(span.info().type(), found, rules);
                if (record(span.info(), masked) == Action.MASK) {
                    edits.add(new Masker.Edit(span.start(), span.end(), masked));
                }
            }
            return edits;
        }

        private Action record(TaintInfo info, String masked) {
            Action action = policy.action(info.origin(), info.action());
            events.add(new TaintEvent(info.type(), masked, info.origin(), info.propagationPath(), sink(),
                policy.severity(info.origin(), info.type()), now));
            if (action == Action.BLOCK) {
                block = true;
            }
            return action;
        }
    }
}
