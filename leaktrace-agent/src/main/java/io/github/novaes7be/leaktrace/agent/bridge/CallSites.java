package io.github.novaes7be.leaktrace.agent.bridge;

import io.github.novaes7be.leaktrace.annotations.Ignore;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Local da aplicação que chamou o sink. Percorre a pilha (só quando há achado) e pula os frames
 * do agente e os da própria classe interceptada (ex.: Logback, construtores de exceção).
 */
final class CallSites {

    private static final String BASE = "io.github.novaes7be.leaktrace.";
    private static final String[] OWN = {"annotations.", "core.", "engine.", "agent.", "rules.", "sinks.",
        "reporter.", "shaded."};
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    private CallSites() {
    }

    /**
     * Local da chamada e os tipos que o código ali suprime com {@code @Ignore}.
     *
     * @param ignored tipos suprimidos; vazio se não há {@code @Ignore}
     */
    record Site(CodeLocation location, Set<SensitiveType> ignored) {

        static final Site UNKNOWN = new Site(CodeLocation.UNKNOWN, Set.of());

        /** {@code true} se {@code type} é suprimido neste local. */
        boolean ignores(SensitiveType type) {
            return ignored.contains(type);
        }
    }

    /** @param interceptedType nome do tipo declarado no {@code InterceptionPoint} */
    static CodeLocation find(String interceptedType) {
        return site(interceptedType).location();
    }

    /** Como {@link #find}, mais o {@code @Ignore} do método (ou do que contém a lambda) e das classes. */
    static Site site(String interceptedType) {
        Optional<StackWalker.StackFrame> frame = WALKER.walk(frames -> frames
            .filter(f -> !isOwn(f.getClassName()) && !isSubtypeOf(f.getDeclaringClass(), interceptedType))
            .findFirst());
        return frame.map(f -> new Site(new CodeLocation(f.getClassName(), f.getMethodName(), f.getFileName(),
            Math.max(f.getLineNumber(), -1)), ignoredAt(f))).orElse(Site.UNKNOWN);
    }

    /**
     * Tipos com {@code @Ignore} no método do frame ou em qualquer classe que o contém. Numa lambda
     * ({@code lambda$metodo$0}) vale o {@code @Ignore} de qualquer método {@code metodo} da classe.
     */
    static Set<SensitiveType> ignoredAt(StackWalker.StackFrame frame) {
        Set<SensitiveType> ignored = EnumSet.noneOf(SensitiveType.class);
        try {
            for (Class<?> type = frame.getDeclaringClass(); type != null; type = type.getEnclosingClass()) {
                add(ignored, type);
            }
            for (AnnotatedElement method : methods(frame)) {
                add(ignored, method);
            }
        } catch (Throwable unreadable) {
            // Anotação ou método ilegível (classe incompleta, segurança): sem @Ignore, achado reportado.
            return ignored;
        }
        return ignored;
    }

    private static AnnotatedElement[] methods(StackWalker.StackFrame frame) {
        Class<?> type = frame.getDeclaringClass();
        String name = frame.getMethodName();
        if (name.startsWith("lambda$")) {
            int end = name.indexOf('$', "lambda$".length());
            String enclosing = end > 0 ? name.substring("lambda$".length(), end) : "";
            return Arrays.stream(type.getDeclaredMethods()).filter(m -> m.getName().equals(enclosing))
                .toArray(Method[]::new);
        }
        Class<?>[] parameters = frame.getMethodType().parameterArray();
        try {
            Executable executable = name.equals("<init>")
                ? type.getDeclaredConstructor(parameters)
                : type.getDeclaredMethod(name, parameters);
            return new AnnotatedElement[] {executable};
        } catch (NoSuchMethodException absent) {
            return new AnnotatedElement[0];
        }
    }

    private static void add(Set<SensitiveType> ignored, AnnotatedElement element) {
        Ignore ignore = element.getAnnotation(Ignore.class);
        if (ignore != null) {
            ignored.addAll(ignore.types().length == 0 ? EnumSet.allOf(SensitiveType.class)
                : Arrays.asList(ignore.types()));
        }
    }

    static boolean isOwn(String className) {
        if (!className.startsWith(BASE)) {
            return false;
        }
        for (String module : OWN) {
            if (className.startsWith(module, BASE.length())) {
                return true;
            }
        }
        return false;
    }

    static boolean isSubtypeOf(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (current.getName().equals(name)) {
                return true;
            }
            for (Class<?> implemented : current.getInterfaces()) {
                if (isSubtypeOf(implemented, name)) {
                    return true;
                }
            }
        }
        return false;
    }
}
