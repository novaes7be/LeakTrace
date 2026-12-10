package io.github.novaes7be.leaktrace.agent;

import java.lang.instrument.Instrumentation;

/**
 * Ponto de entrada do {@code -javaagent}. Só usa classes do JDK até a injeção no bootstrap;
 * qualquer falha desativa o agente com um aviso e a aplicação segue normalmente.
 */
public final class LeakTraceAgent {

    private LeakTraceAgent() {
    }

    public static void premain(String args, Instrumentation instrumentation) {
        start(args, instrumentation);
    }

    public static void agentmain(String args, Instrumentation instrumentation) {
        start(args, instrumentation);
    }

    static void start(String args, Instrumentation instrumentation) {
        try {
            BootstrapInjector.inject(instrumentation, LeakTraceAgent.class.getClassLoader());
            AgentStarter.start(args, instrumentation);
        } catch (Throwable error) {
            AgentLog.warn("desativado: " + error.getClass().getName() + ": " + error.getMessage());
        }
    }
}
