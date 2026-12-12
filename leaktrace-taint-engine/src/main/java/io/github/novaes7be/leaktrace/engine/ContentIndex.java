package io.github.novaes7be.leaktrace.engine;

import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.taint.TaintLookup;
import io.github.novaes7be.leaktrace.core.taint.TaintedSpan;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Valores textuais marcados mais recentemente, para a busca por conteúdo (ADR-004).
 *
 * <p>Buffer circular de tamanho fixo com referências fracas: quando enche, o valor mais antigo sai
 * da busca por conteúdo (continua marcado para a busca por identidade). Não guarda cópias do
 * conteúdo, só a referência ao objeto que a aplicação já mantém.
 *
 * <p>Busca em O(tamanho do texto), independente de quantos valores estão vivos: cada valor entra
 * numa tabela de espalhamento pelo hash do seu prefixo ({@value #SHORT} caracteres, ou
 * {@value #LONG} se o valor tiver pelo menos isso, para prefixos fixos como {@code sk_live_} não
 * colidirem); o texto é percorrido com hash rolante (Rabin-Karp) e só os valores com o mesmo prefixo
 * são comparados. O mesmo conteúdo com o mesmo taint (o mesmo CPF marcado a cada requisição) ocupa
 * uma só entrada, que aponta para a instância mais recente. Leituras em paralelo; escrita exclusiva.
 */
final class ContentIndex {

    static final int SHORT = TaintLookup.MIN_CONTENT_LENGTH;
    static final int LONG = 16;
    private static final int[] PREFIXES = {SHORT, LONG};
    private static final int BASE = 31;
    private static final int NONE = -1;

    private final WeakReference<CharSequence>[] values;
    private final TaintInfo[] infos;
    private final int[] hashes;
    private final int[] tiers;
    private final int[] nextInBucket;
    private final int[] prevInBucket;
    private final int[][] buckets;
    private final int[] perTier = new int[PREFIXES.length];
    private final int mask;
    private final int maxTextLength;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private int next;
    private int count;

    @SuppressWarnings("unchecked")
    ContentIndex(int capacity, int maxTextLength) {
        if (capacity <= 0 || maxTextLength <= 0) {
            throw new IllegalArgumentException("capacity e maxTextLength devem ser positivos");
        }
        this.values = new WeakReference[capacity];
        this.infos = new TaintInfo[capacity];
        this.hashes = new int[capacity];
        this.tiers = new int[capacity];
        this.nextInBucket = new int[capacity];
        this.prevInBucket = new int[capacity];
        int size = Integer.highestOneBit(Math.max(1, capacity * 2 - 1)) << 1;
        this.buckets = new int[PREFIXES.length][size];
        for (int[] table : buckets) {
            Arrays.fill(table, NONE);
        }
        this.mask = size - 1;
        this.maxTextLength = maxTextLength;
    }

    /** Registra um valor recém-marcado; ignora textos curtos demais. */
    void add(CharSequence value, TaintInfo info) {
        if (value.length() < SHORT) {
            return;
        }
        int tier = value.length() >= LONG ? 1 : 0;
        int hash = hash(value, 0, PREFIXES[tier]);
        lock.writeLock().lock();
        try {
            for (int slot = buckets[tier][hash & mask]; slot != NONE; slot = nextInBucket[slot]) {
                CharSequence existing = values[slot].get();
                if (hashes[slot] == hash && existing != null && info.equals(infos[slot])
                    && sameContent(existing, value)) {
                    values[slot] = new WeakReference<>(value);
                    return;
                }
            }
            int slot = next;
            if (values[slot] != null) {
                unlink(slot);
            }
            values[slot] = new WeakReference<>(value);
            infos[slot] = info;
            hashes[slot] = hash;
            tiers[slot] = tier;
            int head = buckets[tier][hash & mask];
            nextInBucket[slot] = head;
            prevInBucket[slot] = NONE;
            if (head != NONE) {
                prevInBucket[head] = slot;
            }
            buckets[tier][hash & mask] = slot;
            perTier[tier]++;
            next = (next + 1) % values.length;
            count = Math.min(count + 1, values.length);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Atualiza o taint de um valor já indexado; nada acontece se ele não estiver no índice. */
    void update(CharSequence value, TaintInfo info) {
        if (value.length() < SHORT) {
            return;
        }
        int tier = value.length() >= LONG ? 1 : 0;
        lock.writeLock().lock();
        try {
            for (int slot = buckets[tier][hash(value, 0, PREFIXES[tier]) & mask]; slot != NONE;
                 slot = nextInBucket[slot]) {
                if (values[slot].get() == value) {
                    infos[slot] = info;
                    return;
                }
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    boolean isEmpty() {
        lock.readLock().lock();
        try {
            return count == 0;
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Ver {@link TaintLookup#findIn}. Texto além de {@code maxTextLength} não é varrido. */
    List<TaintedSpan> findIn(CharSequence text) {
        if (text == null || text.length() < SHORT) {
            return List.of();
        }
        String haystack = text.length() > maxTextLength
            ? text.subSequence(0, maxTextLength).toString()
            : text.toString();
        List<TaintedSpan> all = new ArrayList<>(0);
        lock.readLock().lock();
        try {
            for (int tier = 0; tier < PREFIXES.length; tier++) {
                if (perTier[tier] > 0 && haystack.length() >= PREFIXES[tier]) {
                    scan(haystack, tier, all);
                }
            }
        } finally {
            lock.readLock().unlock();
        }
        return all.isEmpty() ? List.of() : withoutOverlaps(all);
    }

    /** Hash rolante com a janela do nível; chamado com a leitura travada. */
    private void scan(String haystack, int tier, List<TaintedSpan> found) {
        int window = PREFIXES[tier];
        int[] table = buckets[tier];
        int power = 1;
        for (int i = 1; i < window; i++) {
            power *= BASE;
        }
        int hash = hash(haystack, 0, window);
        int last = haystack.length() - window;
        for (int at = 0; ; at++) {
            for (int slot = table[hash & mask]; slot != NONE; slot = nextInBucket[slot]) {
                if (hashes[slot] != hash) {
                    continue;
                }
                CharSequence value = values[slot].get();
                if (value != null && matches(haystack, at, value)) {
                    found.add(new TaintedSpan(at, at + value.length(), infos[slot]));
                }
            }
            if (at == last) {
                return;
            }
            hash = (hash - haystack.charAt(at) * power) * BASE + haystack.charAt(at + window);
        }
    }

    private static boolean matches(String haystack, int at, CharSequence value) {
        int length = value.length();
        if (at + length > haystack.length()) {
            return false;
        }
        if (value instanceof String string) {
            return haystack.regionMatches(at, string, 0, length);
        }
        for (int i = 0; i < length; i++) {
            if (haystack.charAt(at + i) != value.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameContent(CharSequence a, CharSequence b) {
        if (a.length() != b.length()) {
            return false;
        }
        for (int i = 0; i < a.length(); i++) {
            if (a.charAt(i) != b.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static int hash(CharSequence text, int from, int window) {
        int hash = 0;
        for (int i = from; i < from + window; i++) {
            hash = hash * BASE + text.charAt(i);
        }
        return hash;
    }

    /** Tira {@code slot} da sua lista na tabela, em O(1) (chamado com a escrita travada). */
    private void unlink(int slot) {
        int tier = tiers[slot];
        int before = prevInBucket[slot];
        int after = nextInBucket[slot];
        if (before == NONE) {
            buckets[tier][hashes[slot] & mask] = after;
        } else {
            nextInBucket[before] = after;
        }
        if (after != NONE) {
            prevInBucket[after] = before;
        }
        perTier[tier]--;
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
