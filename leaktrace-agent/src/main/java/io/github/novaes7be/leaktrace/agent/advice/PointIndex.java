package io.github.novaes7be.leaktrace.agent.advice;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Índice do {@code InterceptionPoint} dentro do sink. Valor constante ligado na instrumentação. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface PointIndex {
}
