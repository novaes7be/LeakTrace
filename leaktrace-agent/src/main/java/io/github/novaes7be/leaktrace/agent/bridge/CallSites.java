package io.github.novaes7be.leaktrace.agent.bridge;

import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import java.util.Optional;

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

    /** @param interceptedType nome do tipo declarado no {@code InterceptionPoint} */
    static CodeLocation find(String interceptedType) {
        Optional<StackWalker.StackFrame> frame = WALKER.walk(frames -> frames
            .filter(f -> !isOwn(f.getClassName()) && !isSubtypeOf(f.getDeclaringClass(), interceptedType))
            .findFirst());
        return frame.map(f -> new CodeLocation(f.getClassName(), f.getMethodName(), f.getFileName(),
            Math.max(f.getLineNumber(), -1))).orElse(CodeLocation.UNKNOWN);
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
