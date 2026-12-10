package io.github.novaes7be.leaktrace.core.taint;

import java.util.Objects;

/**
 * Trecho de um texto que contém, literalmente, um valor marcado e ainda vivo (ADR-004).
 * Guarda só posições e a informação de taint, nunca o conteúdo.
 *
 * @param start índice inicial no texto consultado, inclusivo
 * @param end   índice final, exclusivo
 * @param info  taint do valor encontrado
 */
public record TaintedSpan(int start, int end, TaintInfo info) {

    public TaintedSpan {
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("intervalo inválido: [" + start + ", " + end + ")");
        }
        Objects.requireNonNull(info, "info");
    }
}
