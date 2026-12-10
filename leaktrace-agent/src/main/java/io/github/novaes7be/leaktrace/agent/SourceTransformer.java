package io.github.novaes7be.leaktrace.agent;

import io.github.novaes7be.leaktrace.agent.advice.ActionName;
import io.github.novaes7be.leaktrace.agent.advice.OriginName;
import io.github.novaes7be.leaktrace.agent.advice.ParameterIndex;
import io.github.novaes7be.leaktrace.agent.advice.SourceParameterAdvice;
import io.github.novaes7be.leaktrace.agent.advice.SourceReturnAdvice;
import io.github.novaes7be.leaktrace.agent.advice.TypeName;
import io.github.novaes7be.leaktrace.annotations.Ignore;
import io.github.novaes7be.leaktrace.annotations.Sensitive;
import java.security.ProtectionDomain;
import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.description.annotation.AnnotationDescription;
import net.bytebuddy.description.annotation.AnnotationList;
import net.bytebuddy.description.annotation.AnnotationValue;
import net.bytebuddy.description.enumeration.EnumerationDescription;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.description.method.ParameterDescription;
import net.bytebuddy.description.type.TypeDescription;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.matcher.ElementMatchers;
import net.bytebuddy.utility.JavaModule;

/**
 * Para cada parâmetro {@code @Sensitive} e cada método {@code @Sensitive} de um tipo, aplica o
 * advice correspondente com tipo, ação e origem fixados como constantes.
 *
 * <p>Só marca texto ({@code CharSequence}, {@code char[]}, {@code byte[]}). {@code @Ignore} no
 * parâmetro, no método ou na classe impede a marcação dos tipos listados (todos, se vazio).
 * Origem: {@code Classe#parametro} em construtores, {@code Classe#metodo.parametro} em métodos e
 * {@code Classe#metodo} em retornos; num record, construtor e accessor geram a mesma origem.
 */
final class SourceTransformer implements AgentBuilder.Transformer {

    private static final String MASK = "MASK";

    @Override
    public DynamicType.Builder<?> transform(DynamicType.Builder<?> builder, TypeDescription type,
                                            ClassLoader loader, JavaModule module, ProtectionDomain domain) {
        DynamicType.Builder<?> result = builder;
        for (MethodDescription.InDefinedShape method : type.getDeclaredMethods()) {
            if (method.isAbstract() || method.isNative() || method.isTypeInitializer()) {
                continue;
            }
            for (ParameterDescription.InDefinedShape parameter : method.getParameters()) {
                AnnotationList annotations = parameter.getDeclaredAnnotations();
                if (annotations.isAnnotationPresent(Sensitive.class) && isText(parameter.getType().asErasure())) {
                    result = apply(result, type, method, annotations, parameter);
                }
            }
            AnnotationList annotations = method.getDeclaredAnnotations();
            if (method.isMethod() && annotations.isAnnotationPresent(Sensitive.class)
                && isText(method.getReturnType().asErasure())) {
                result = apply(result, type, method, annotations, null);
            }
        }
        return result;
    }

    private static DynamicType.Builder<?> apply(DynamicType.Builder<?> builder, TypeDescription type,
                                                MethodDescription.InDefinedShape method, AnnotationList annotations,
                                                ParameterDescription.InDefinedShape parameter) {
        AnnotationDescription sensitive = annotations.ofType(Sensitive.class);
        String sensitiveType = enumName(sensitive.getValue("type"), null);
        String action = enumName(sensitive.getValue("action"), MASK);
        if (sensitiveType == null || isIgnored(sensitiveType, annotations, method, type)) {
            return builder;
        }
        Advice.WithCustomMapping mapping = Advice.withCustomMapping()
            .bind(TypeName.class, sensitiveType)
            .bind(ActionName.class, action)
            .bind(OriginName.class, origin(type, method, parameter));
        Advice advice = parameter == null
            ? mapping.bind(ParameterIndex.class, -1).to(SourceReturnAdvice.class)
            : mapping.bind(ParameterIndex.class, parameter.getIndex()).to(SourceParameterAdvice.class);
        return builder.visit(advice.on(ElementMatchers.is(method)));
    }

    static String origin(TypeDescription type, MethodDescription method, ParameterDescription parameter) {
        String name = type.getName() + "#";
        if (parameter == null) {
            return name + method.getName();
        }
        String parameterName = parameter.isNamed() ? parameter.getName() : "arg" + parameter.getIndex();
        return method.isConstructor() ? name + parameterName : name + method.getName() + "." + parameterName;
    }

    static boolean isText(TypeDescription type) {
        return type.isAssignableTo(CharSequence.class) || type.represents(char[].class)
            || type.represents(byte[].class);
    }

    private static boolean isIgnored(String sensitiveType, AnnotationList parameterOrMethod,
                                     MethodDescription method, TypeDescription type) {
        return ignores(parameterOrMethod, sensitiveType)
            || ignores(method.getDeclaredAnnotations(), sensitiveType)
            || ignores(type.getDeclaredAnnotations(), sensitiveType);
    }

    private static boolean ignores(AnnotationList annotations, String sensitiveType) {
        if (!annotations.isAnnotationPresent(Ignore.class)) {
            return false;
        }
        AnnotationValue<?, ?> value = annotations.ofType(Ignore.class).getValue("types");
        EnumerationDescription[] types = value.resolve(EnumerationDescription[].class);
        if (types.length == 0) {
            return true;
        }
        for (EnumerationDescription ignored : types) {
            if (ignored.getValue().equals(sensitiveType)) {
                return true;
            }
        }
        return false;
    }

    private static String enumName(AnnotationValue<?, ?> value, String fallback) {
        try {
            return value.resolve(EnumerationDescription.class).getValue();
        } catch (Throwable unresolved) {
            return fallback;
        }
    }
}
