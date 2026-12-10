package io.github.novaes7be.leaktrace.engine;

import io.github.novaes7be.leaktrace.core.event.PropagationStep;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.taint.TaintLookup;
import io.github.novaes7be.leaktrace.core.taint.TaintedSpan;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Motor de taint: marca objetos por identidade, propaga entre objetos e responde consultas por
 * identidade e por conteúdo (ADR-001, ADR-004).
 *
 * <p>Thread-safe. Nenhum método lança exceção para quem chama: erros internos viram "não marcado".
 * O motor nunca copia o conteúdo dos valores; guarda só referências fracas aos objetos que a
 * aplicação já tem.
 */
public final class TaintEngine implements TaintLookup {

    /** Valores textuais mais recentes considerados pela busca por conteúdo. */
    public static final int DEFAULT_CONTENT_CAPACITY = 4096;

    /** Tamanho máximo de texto varrido pela busca por conteúdo. */
    public static final int DEFAULT_MAX_TEXT_LENGTH = 64 * 1024;

    private final WeakIdentityMap<TaintInfo> tainted = new WeakIdentityMap<>();
    private final ContentIndex content;
    private volatile boolean marked;

    public TaintEngine() {
        this(DEFAULT_CONTENT_CAPACITY, DEFAULT_MAX_TEXT_LENGTH);
    }

    public TaintEngine(int contentCapacity, int maxTextLength) {
        this.content = new ContentIndex(contentCapacity, maxTextLength);
    }

    /**
     * Marca {@code value}. Ignora {@code null} e tipos que a JVM compartilha entre usos
     * ({@code Number}, {@code Boolean}, {@code Character}, {@code Enum}), para não marcar valores
     * de cache. Marcar de novo o mesmo objeto troca o taint.
     *
     * @return {@code true} se o valor ficou marcado
     */
    public boolean mark(Object value, TaintInfo info) {
        try {
            if (!isMarkable(value) || info == null) {
                return false;
            }
            TaintInfo previous = tainted.put(value, info);
            marked = true;
            if (value instanceof CharSequence text && !info.equals(previous)) {
                if (previous == null) {
                    content.add(text, info);
                } else {
                    content.update(text, info);
                }
            }
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * Copia o taint de {@code from} para {@code to}, acrescentando {@code step} ao caminho. Nada
     * acontece se {@code from} não estiver marcado ou se {@code from == to}.
     *
     * @return {@code true} se {@code to} ficou marcado
     */
    public boolean propagate(Object from, Object to, PropagationStep step) {
        try {
            if (from == to || step == null) {
                return false;
            }
            TaintInfo source = tainted.get(from);
            if (source == null) {
                return false;
            }
            List<PropagationStep> path = new ArrayList<>(source.propagationPath());
            path.add(step);
            return mark(to, new TaintInfo(source.type(), source.action(), source.origin(), path));
        } catch (Throwable error) {
            return false;
        }
    }

    @Override
    public Optional<TaintInfo> lookup(Object value) {
        try {
            return Optional.ofNullable(tainted.get(value));
        } catch (Throwable error) {
            return Optional.empty();
        }
    }

    @Override
    public List<TaintedSpan> findIn(CharSequence text) {
        try {
            return content.findIn(text);
        } catch (Throwable error) {
            return List.of();
        }
    }

    /**
     * {@code true} se algum valor já foi marcado nesta JVM. Leitura de um campo volátil: é o teste
     * do caminho comum nos sinks, antes de qualquer outro trabalho.
     */
    public boolean hasMarks() {
        return marked;
    }

    /** {@code true} se nenhum valor textual está indexado: atalho para o caminho comum. */
    public boolean hasNoContent() {
        return content.isEmpty();
    }

    /** Quantidade de objetos marcados e vivos. */
    public int size() {
        return tainted.size();
    }

    private static boolean isMarkable(Object value) {
        return value != null
            && !(value instanceof Number)
            && !(value instanceof Boolean)
            && !(value instanceof Character)
            && !(value instanceof Enum<?>)
            && !(value instanceof Class<?>);
    }

    @Override
    public String toString() {
        return "TaintEngine[size=" + size() + "]";
    }
}
