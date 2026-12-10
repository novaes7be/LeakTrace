package io.github.novaes7be.leaktrace.core.sink;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.rule.Rule;
import java.util.List;

/**
 * Política efetiva entregue ao sink a cada chamada: o que fazer com um achado e com que
 * gravidade, já aplicada a configuração (ver ARQUITETURA, seção Configuração).
 *
 * <p>Responsabilidade: resolver ação e severidade a partir da origem do taint e expor as regras
 * ativas para o sink varrer texto. Implementada pelo agente a partir de {@code LeakTraceConfig}.
 *
 * <p>Não deve: inspecionar valores, filtrar por allowlist ou severidade mínima (o pipeline de
 * eventos faz isso depois do sink), nem lançar exceção.
 */
public interface SinkPolicy {

    /** Regras ativas, já sem as desligadas na configuração. Imutável. */
    List<Rule> rules();

    /**
     * Ação efetiva. Precedência: {@code alert-only} &gt; {@code rules[].action} (só para origem
     * {@link Origin.Kind#RULE}) &gt; {@code declared} (ação do {@code @Sensitive}).
     */
    Action action(Origin origin, Action declared);

    /**
     * Severidade efetiva. Para origem {@link Origin.Kind#RULE}: {@code rules[].severity} &gt;
     * {@code Rule#defaultSeverity()}. Para fonte anotada: {@link #defaultSeverity(SensitiveType)}.
     */
    Severity severity(Origin origin, SensitiveType type);

    /** Severidade de um dado anotado, sem regra associada. */
    static Severity defaultSeverity(SensitiveType type) {
        return switch (type) {
            case PASSWORD, TOKEN, API_KEY -> Severity.CRITICAL;
            case CPF, CNPJ, CREDIT_CARD -> Severity.HIGH;
            case EMAIL, PHONE, OTHER -> Severity.MEDIUM;
        };
    }
}
