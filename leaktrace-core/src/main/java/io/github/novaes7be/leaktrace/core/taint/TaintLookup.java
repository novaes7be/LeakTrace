package io.github.novaes7be.leaktrace.core.taint;

import java.util.List;
import java.util.Optional;

/**
 * Visão somente-leitura do motor de taint, entregue aos sinks.
 *
 * <p>Responsabilidade: responder se um objeto específico está marcado (por identidade, ADR-001)
 * e quais valores marcados aparecem dentro de um texto (por conteúdo, ADR-004). Implementado pelo
 * {@code leaktrace-taint-engine}.
 *
 * <p>Não deve: marcar ou desmarcar valores, comparar objetos por {@code equals} em
 * {@link #lookup} (dois objetos com o mesmo conteúdo não compartilham taint), devolver o conteúdo
 * encontrado nem lançar exceção; em erro, retorna vazio.
 */
public interface TaintLookup {

    /** Valores com menos caracteres que isto não são procurados por {@link #findIn}. */
    int MIN_CONTENT_LENGTH = 4;

    /** Informação de taint do objeto, ou vazio se não rastreado. Aceita {@code null}. */
    Optional<TaintInfo> lookup(Object value);

    /**
     * Valores marcados e vivos ({@code CharSequence} com pelo menos {@link #MIN_CONTENT_LENGTH}
     * caracteres) contidos literalmente em {@code text}, em ordem de posição e sem sobreposição
     * (na disputa, vence o trecho que começa antes e, empatado, o mais longo).
     *
     * <p>Cobre dados que perderam a identidade no caminho, como {@code "x=" + valor}, que o javac
     * compila para {@code invokedynamic}. A implementação pode limitar a busca (quantidade de
     * valores, tamanho do texto) para manter o custo baixo; vazio também significa "não procurado".
     * Aceita {@code null}.
     */
    List<TaintedSpan> findIn(CharSequence text);
}
