package io.github.novaes7be.leaktrace.agent;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.engine.TaintEngine;
import java.io.IOException;
import java.lang.instrument.Instrumentation;
import java.nio.file.Path;
import net.bytebuddy.dynamic.ClassFileLocator;

/**
 * Monta os componentes e liga a ponte. Só é carregada depois da injeção no bootstrap, porque
 * referencia classes do core e do engine.
 */
final class AgentStarter {

    private AgentStarter() {
    }

    /**
     * @param bootstrapJar jar anexado ao bootstrap, ou {@code null} se as classes já estavam lá
     * @return o pipeline, para o chamador (ou o teste) poder fechá-lo
     */
    static EventPipeline start(String args, Instrumentation instrumentation, Path bootstrapJar) throws IOException {
        LeakTraceConfig config = AgentArgs.load(args, Path.of(""), AgentLog::warn);
        Components components = Components.load(AgentStarter.class.getClassLoader());
        EventPipeline pipeline = new EventPipeline(config, components.reporters());
        LeakTraceBridge.install(new TaintEngine(), components.sinks(),
            new ConfigPolicy(config, components.activeRules(config)), pipeline);
        LeakTraceBridge.onReconfigure(fromSpring -> {
            LeakTraceConfig merged = AgentArgs.merge(args, fromSpring);
            pipeline.reconfigure(merged);
            LeakTraceBridge.replacePolicy(new ConfigPolicy(merged, components.activeRules(merged)));
        });
        ClassFileLocator bootstrapClasses = bootstrapJar == null
            ? ClassFileLocator.NoOp.INSTANCE
            : ClassFileLocator.ForJarFile.of(bootstrapJar.toFile());
        Installer.installSources(instrumentation, bootstrapClasses);
        Installer.installSinks(instrumentation, components.sinks(), bootstrapClasses);
        Runtime.getRuntime().addShutdownHook(new Thread(pipeline::close, "leaktrace-shutdown"));
        return pipeline;
    }
}
