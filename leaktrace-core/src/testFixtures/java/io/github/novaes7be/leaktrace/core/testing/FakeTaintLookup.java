package io.github.novaes7be.leaktrace.core.testing;

import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.taint.TaintLookup;
import io.github.novaes7be.leaktrace.core.taint.TaintedSpan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link TaintLookup} por identidade, como o motor real (ADR-001), com busca por conteúdo sem
 * limites (ADR-004) e referências fortes: adequado só para testes curtos.
 */
public final class FakeTaintLookup implements TaintLookup {

    private final Map<Object, TaintInfo> tainted = new IdentityHashMap<>();

    /** Marca {@code value} e o devolve, para uso inline. */
    public synchronized <T> T taint(T value, TaintInfo info) {
        tainted.put(value, info);
        return value;
    }

    @Override
    public synchronized Optional<TaintInfo> lookup(Object value) {
        return value == null ? Optional.empty() : Optional.ofNullable(tainted.get(value));
    }

    @Override
    public synchronized List<TaintedSpan> findIn(CharSequence text) {
        if (text == null) {
            return List.of();
        }
        String haystack = text.toString();
        List<TaintedSpan> all = new ArrayList<>();
        for (Map.Entry<Object, TaintInfo> entry : tainted.entrySet()) {
            if (!(entry.getKey() instanceof CharSequence value) || value.length() < MIN_CONTENT_LENGTH) {
                continue;
            }
            String needle = value.toString();
            for (int at = haystack.indexOf(needle); at >= 0; at = haystack.indexOf(needle, at + 1)) {
                all.add(new TaintedSpan(at, at + needle.length(), entry.getValue()));
            }
        }
        all.sort(Comparator.comparingInt(TaintedSpan::start)
            .thenComparing(Comparator.comparingInt(TaintedSpan::end).reversed()));
        List<TaintedSpan> result = new ArrayList<>();
        int covered = 0;
        for (TaintedSpan span : all) {
            if (span.start() >= covered) {
                result.add(span);
                covered = span.end();
            }
        }
        return List.copyOf(result);
    }
}
