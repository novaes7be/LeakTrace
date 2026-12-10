package io.github.novaes7be.leaktrace.agent.it;

/**
 * Aplicação mínima executada numa JVM filha com {@code -javaagent} pelo {@code AgentJarIT}.
 * Código de saída: 0 = ponte no bootstrap e ativa; 3 = ponte fora do bootstrap; 4 = inativa;
 * 5 = ponte ausente.
 */
public final class ChildMain {

    private static final String BRIDGE = "io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge";

    private ChildMain() {
    }

    public static void main(String[] args) throws Exception {
        Class<?> bridge;
        try {
            bridge = Class.forName(BRIDGE);
        } catch (ClassNotFoundException absent) {
            System.exit(5);
            return;
        }
        if (bridge.getClassLoader() != null) {
            System.exit(3);
        }
        boolean active = (Boolean) bridge.getMethod("isActive").invoke(null);
        System.exit(active ? 0 : 4);
    }
}
