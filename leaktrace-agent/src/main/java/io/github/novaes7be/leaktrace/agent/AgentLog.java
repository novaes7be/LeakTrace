package io.github.novaes7be.leaktrace.agent;

/**
 * Avisos do próprio agente, via {@link System.Logger} (JDK). Usado só em falhas de
 * inicialização; mensagens nunca contêm dados da aplicação.
 */
final class AgentLog {

    private static final System.Logger LOG = System.getLogger("io.github.novaes7be.leaktrace");

    private AgentLog() {
    }

    static void warn(String message) {
        try {
            LOG.log(System.Logger.Level.WARNING, "[LeakTrace] " + message);
        } catch (Throwable ignored) {
            // nada a fazer: o agente não pode derrubar a aplicação
        }
    }
}
