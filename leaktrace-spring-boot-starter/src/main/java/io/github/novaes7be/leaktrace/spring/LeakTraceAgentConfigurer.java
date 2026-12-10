package io.github.novaes7be.leaktrace.spring;

import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.InitializingBean;

/**
 * Entrega a configuração ao agente quando o contexto sobe. A ponte do agente fica no bootstrap e
 * é acessada por reflexão: o starter não depende do agente e funciona sem ele (não faz nada).
 * Argumentos passados explicitamente no {@code -javaagent} vencem as propriedades.
 */
public class LeakTraceAgentConfigurer implements InitializingBean {

    static final String BRIDGE = "io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge";
    private static final Log LOG = LogFactory.getLog(LeakTraceAgentConfigurer.class);

    /** Resultado da entrega. */
    public enum Status {
        /** Ainda não tentou. */
        PENDING,
        /** O agente aplicou a configuração. */
        APPLIED,
        /** Sem agente ativo nesta JVM: nada a fazer. */
        AGENT_NOT_ACTIVE,
        /** O agente existe, mas a entrega falhou (ex.: classloader que não delega ao bootstrap). */
        FAILED
    }

    private final LeakTraceConfig config;
    private final ClassLoader loader;
    private final String bridgeName;
    private volatile Status status = Status.PENDING;

    public LeakTraceAgentConfigurer(LeakTraceConfig config) {
        this(config, LeakTraceAgentConfigurer.class.getClassLoader(), BRIDGE);
    }

    LeakTraceAgentConfigurer(LeakTraceConfig config, ClassLoader loader, String bridgeName) {
        this.config = config;
        this.loader = loader;
        this.bridgeName = bridgeName;
    }

    @Override
    public void afterPropertiesSet() {
        status = apply();
        if (status == Status.APPLIED) {
            LOG.info("[LeakTrace] configuração do Spring aplicada ao agente");
        }
    }

    public Status status() {
        return status;
    }

    public LeakTraceConfig config() {
        return config;
    }

    Status apply() {
        Class<?> bridge;
        try {
            bridge = Class.forName(bridgeName, false, loader);
        } catch (ClassNotFoundException | LinkageError absent) {
            return Status.AGENT_NOT_ACTIVE;
        }
        try {
            Method reconfigure = bridge.getMethod("reconfigure", LeakTraceConfig.class);
            return Boolean.TRUE.equals(reconfigure.invoke(null, config)) ? Status.APPLIED : Status.AGENT_NOT_ACTIVE;
        } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException | LinkageError error) {
            LOG.warn("[LeakTrace] configuração não entregue ao agente: " + error.getClass().getSimpleName()
                + " (o agente e o starter são da mesma versão?)");
            return Status.FAILED;
        }
    }
}
