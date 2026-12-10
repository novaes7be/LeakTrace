package io.github.novaes7be.leaktrace.engine;

import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.taint.TaintLookup;
import io.github.novaes7be.leaktrace.core.taint.TaintedSpan;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Valores textuais marcados mais recentemente, para a busca por conteúdo (ADR-004).
 *
 * <p>Buffer circular de tamanho fixo com referências fracas: quando enche, o valor mais antigo sai
 * da busca por conteúdo (continua marcado para a busca por identidade). Não guarda cópias do
 * conteúdo, só a referência ao objeto que a aplicação já mantém.
 */
final class ContentIndex {

    private final WeakReference<CharSequence>[] values;
    private final TaintInfo[] infos;
    private final int maxTextLength;
    private int next;
    private int count;

    @SuppressWarnings("unchecked")
    ContentIndex(int capacity, int maxTextLength) {
        if (capacity <= 0 || maxTextLength <= 0) {
            throw new IllegalArgumentException("capacity e maxTextLength devem ser positivos");
        }
        this.values = new WeakReference[capacity];
        this.infos = new TaintInfo[capacity];
        this.maxTextLength = maxTextLength;
    }

    /** Registra um valor recém-marcado; ignora textos curtos demais. */
    synchronized void add(CharSequence value, TaintInfo info) {
        if (value.length() < TaintLookup.MIN_CONTENT_LENGTH) {
            return;
        }
        values[next] = new WeakReference<>(value);
        infos[next] = info;
        next = (next + 1) % values.length;
        count = Math.min(count + 1, values.length);
    }

    /** Atualiza o taint de um valor já indexado; nada acontece se ele não estiver no índice. */
    synchronized void update(CharSequence value, TaintInfo info) {
        for (int i = 0; i < values.length; i++) {
            WeakReference<CharSequence> ref = values[i];
            if (ref != null && ref.get() == value) {
                infos[i] = info;
                return;
            }
        }
    }

    boolean isEmpty() {
        synchronized (this) {
            return count == 0;
        }
    }

    /** Ver {@link TaintLookup#findIn}. Texto além de {@code maxTextLength} não é varrido. */
    List<TaintedSpan> findIn(CharSequence text) {
        if (text == null || text.length() < TaintLookup.MIN_CONTENT_LENGTH) {
            return List.of();
        }
        List<CharSequence> liveValues = new ArrayList<>();
        List<TaintInfo> liveInfos = new ArrayList<>();
        synchronized (this) {
            if (count == 0) {
                return List.of();
            }
            for (int i = 0; i < values.length; i++) {
                CharSequence value = values[i] == null ? null : values[i].get();
                if (value != null) {
                    liveValues.add(value);
                    liveInfos.add(infos[i]);
                }
            }
        }
        String haystack = text.length() > maxTextLength
            ? text.subSequence(0, maxTextLength).toString()
            : text.toString();
        List<TaintedSpan> all = new ArrayList<>();
        for (int i = 0; i < liveValues.size(); i++) {
            String needle = liveValues.get(i).toString();
            for (int at = haystack.indexOf(needle); at >= 0; at = haystack.indexOf(needle, at + 1)) {
                all.add(new TaintedSpan(at, at + needle.length(), liveInfos.get(i)));
            }
        }
        return withoutOverlaps(all);
    }

    /** Vence o trecho que começa antes e, empatado, o mais longo. */
    static List<TaintedSpan> withoutOverlaps(List<TaintedSpan> spans) {
        if (spans.isEmpty()) {
            return List.of();
        }
        List<TaintedSpan> sorted = new ArrayList<>(spans);
        sorted.sort(Comparator.comparingInt(TaintedSpan::start)
            .thenComparing(Comparator.comparingInt(TaintedSpan::end).reversed()));
        List<TaintedSpan> result = new ArrayList<>();
        int covered = 0;
        for (TaintedSpan span : sorted) {
            if (span.start() >= covered) {
                result.add(span);
                covered = span.end();
            }
        }
        return List.copyOf(result);
    }
}
