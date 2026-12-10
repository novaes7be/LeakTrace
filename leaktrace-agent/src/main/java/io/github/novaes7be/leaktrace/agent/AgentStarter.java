package io.github.novaes7be.leaktrace.agent;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.engine.TaintEngine;
import java.lang.instrument.Instrumentation;

/**
 * Monta os componentes e liga a ponte. Só é carregada depois da injeção no bootstrap, porque
 * referencia classes do core e do engine.
 */
final class AgentStarter {

    private AgentStarter() {
    }

    /** @return o pipeline, para o chamador (ou o teste) poder fechá-lo */
    static EventPipeline start(String args, Instrumentation instrumentation) {
        LeakTraceConfig config = AgentArgs.parse(args);
        Components components = Components.load(config, AgentStarter.class.getClassLoader());
        EventPipeline pipeline = new EventPipeline(config, components.reporters());
        LeakTraceBridge.install(new TaintEngine(), components.sinks(),
            new ConfigPolicy(config, components.rules()), pipeline);
        Installer.installSources(instrumentation);
        Runtime.getRuntime().addShutdownHook(new Thread(pipeline::close, "leaktrace-shutdown"));
        return pipeline;
    }
}
