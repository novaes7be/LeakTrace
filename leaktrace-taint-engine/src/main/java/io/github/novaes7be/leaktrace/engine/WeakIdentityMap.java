package io.github.novaes7be.leaktrace.engine;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Mapa com chaves fracas comparadas por identidade ({@code ==}), seguro para várias threads
 * (ADR-001).
 *
 * <p>Diferente de {@link java.util.WeakHashMap}, duas chaves com o mesmo conteúdo são entradas
 * distintas. A entrada some sozinha depois que a chave é coletada pelo GC; a limpeza acontece nas
 * escritas e em {@link #size()}. O mapa é dividido em segmentos, cada um com seu próprio lock.
 *
 * @param <V> tipo do valor; os valores são referências fortes, então não devem apontar de volta
 *            para a chave
 */
public final class WeakIdentityMap<V> {

    private static final int SEGMENTS = 16;

    private final Segment<V>[] segments;

    @SuppressWarnings("unchecked")
    public WeakIdentityMap() {
        segments = new Segment[SEGMENTS];
        for (int i = 0; i < SEGMENTS; i++) {
            segments[i] = new Segment<>();
        }
    }

    /** Associa {@code value} a {@code key}; devolve o valor anterior ou {@code null}. */
    public V put(Object key, V value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        int hash = System.identityHashCode(key);
        return segmentFor(hash).put(key, hash, value);
    }

    /** Valor associado a {@code key}, ou {@code null}. Aceita {@code null}. */
    public V get(Object key) {
        if (key == null) {
            return null;
        }
        int hash = System.identityHashCode(key);
        return segmentFor(hash).get(key, hash);
    }

    /** Remove a entrada de {@code key}; devolve o valor removido ou {@code null}. */
    public V remove(Object key) {
        if (key == null) {
            return null;
        }
        int hash = System.identityHashCode(key);
        return segmentFor(hash).remove(key, hash);
    }

    /** Quantidade de entradas vivas, após limpar as coletadas. */
    public int size() {
        int total = 0;
        for (Segment<V> segment : segments) {
            total += segment.size();
        }
        return total;
    }

    private Segment<V> segmentFor(int hash) {
        int spread = hash ^ (hash >>> 16);
        return segments[spread & (SEGMENTS - 1)];
    }

    private static final class Segment<V> {

        private final Map<Key, V> entries = new HashMap<>();
        private final ReferenceQueue<Object> queue = new ReferenceQueue<>();

        synchronized V put(Object key, int hash, V value) {
            expunge();
            return entries.put(new WeakKey(key, hash, queue), value);
        }

        synchronized V get(Object key, int hash) {
            return entries.get(new Probe(key, hash));
        }

        synchronized V remove(Object key, int hash) {
            expunge();
            return entries.remove(new Probe(key, hash));
        }

        synchronized int size() {
            expunge();
            return entries.size();
        }

        private void expunge() {
            for (Reference<?> ref = queue.poll(); ref != null; ref = queue.poll()) {
                entries.remove(ref);
            }
        }
    }

    /** Chave comparável por identidade do referente; {@code hash} é fixado na criação. */
    private abstract static class Key {

        abstract Object referent();

        abstract int hash();

        @Override
        public final int hashCode() {
            return hash();
        }

        @Override
        public final boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Key that)) {
                return false;
            }
            Object mine = referent();
            return mine != null && mine == that.referent();
        }
    }

    /** Chave armazenada: referência fraca registrada na fila de limpeza. */
    private static final class WeakKey extends Key {

        private final WeakReference<Object> ref;
        private final int hash;

        WeakKey(Object referent, int hash, ReferenceQueue<Object> queue) {
            this.ref = new QueuedRef(referent, queue, this);
            this.hash = hash;
        }

        @Override
        Object referent() {
            return ref.get();
        }

        @Override
        int hash() {
            return hash;
        }
    }

    /** Referência fraca que sabe qual {@link WeakKey} remover quando coletada. */
    private static final class QueuedRef extends WeakReference<Object> {

        private final WeakKey owner;

        QueuedRef(Object referent, ReferenceQueue<Object> queue, WeakKey owner) {
            super(referent, queue);
            this.owner = owner;
        }

        @Override
        public boolean equals(Object other) {
            return other == this || other == owner;
        }

        @Override
        public int hashCode() {
            return owner.hash();
        }
    }

    /** Chave temporária, forte, usada só para consulta. */
    private static final class Probe extends Key {

        private final Object referent;
        private final int hash;

        Probe(Object referent, int hash) {
            this.referent = referent;
            this.hash = hash;
        }

        @Override
        Object referent() {
            return referent;
        }

        @Override
        int hash() {
            return hash;
        }
    }
}
