package io.github.novaes7be.leaktrace.annotations;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Suprime achados do LeakTrace no elemento anotado.
 *
 * <p>Em um parâmetro, método ou tipo com {@code @Sensitive}: o valor não é marcado como fonte.
 * Em um método ou tipo que chama um sink (por exemplo, uma trilha de auditoria que precisa do
 * valor completo): a chamada feita dali segue sem alteração e sem evento para os tipos listados,
 * inclusive em lambdas do método e em classes aninhadas. Vale o método que chama o sink
 * diretamente, não quem chamou esse método.
 *
 * <p>Não faz: não desmarca valores já marcados, não impede que as regras (CPF, CNPJ, cartão)
 * achem o valor em outro sink, e não desliga o agente. Falso positivo de regra fora do código
 * anotado: use a allowlist da configuração.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.FIELD, ElementType.PARAMETER,
    ElementType.RECORD_COMPONENT})
public @interface Ignore {

    /** Tipos suprimidos. Vazio significa todos. */
    SensitiveType[] types() default {};

    /** Justificativa obrigatória, exibida em relatórios para auditoria. */
    String reason();
}
