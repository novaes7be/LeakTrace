package io.github.novaes7be.leaktrace.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AgentStartTest {

    @TempDir
    Path dir;

    private final List<JarFile> appended = new ArrayList<>();
    private final Instrumentation instrumentation = (Instrumentation) Proxy.newProxyInstance(
        getClass().getClassLoader(), new Class<?>[] {Instrumentation.class}, (proxy, method, args) -> {
            if (method.getName().equals("appendToBootstrapClassLoaderSearch")) {
                appended.add((JarFile) args[0]);
            }
            if (method.getReturnType() == boolean.class) {
                return true;
            }
            return method.getReturnType().isArray() ? new Class<?>[0] : null;
        });

    @AfterEach
    void tearDown() throws IOException {
        LeakTraceBridge.uninstall();
        for (JarFile jar : appended) {
            jar.close();
        }
    }

    @Test
    void starterInstallsBridgeWithDiscoveredComponents() throws IOException {
        EventPipeline pipeline = AgentStarter.start("minSeverity=LOW", instrumentation, null);

        assertTrue(LeakTraceBridge.isActive());
        pipeline.close();
    }

    @Test
    void springConfigurationReachesThePolicyButExplicitArgumentsWin() throws IOException {
        EventPipeline pipeline = AgentStarter.start("minSeverity=LOW", instrumentation, null);
        Origin origin = new Origin(Origin.Kind.ANNOTATION, "a.B#c", CodeLocation.UNKNOWN);
        assertEquals(Action.MASK, LeakTraceBridge.currentPolicy().action(origin, Action.MASK));

        assertTrue(LeakTraceBridge.reconfigure(new LeakTraceConfig(
            List.of(new RuleConfig("br.cnpj", false, Optional.empty(), Optional.empty())), List.of(), true,
            Severity.CRITICAL)));

        assertEquals(Action.ALERT, LeakTraceBridge.currentPolicy().action(origin, Action.MASK));
        assertEquals(List.of("br.cpf", "card.pan"),
            LeakTraceBridge.currentPolicy().rules().stream().map(r -> r.id()).toList());
        pipeline.close();
    }

    @Test
    void premainWithoutBootstrapJarDisablesAgentWithoutThrowing() {
        LeakTraceAgent.premain("", instrumentation);
        LeakTraceAgent.agentmain("", instrumentation);

        assertFalse(LeakTraceBridge.isActive());
        assertTrue(appended.isEmpty());
    }

    @Test
    void injectorExtractsAndAppendsTheBootstrapJar() throws IOException {
        Path resources = Files.createDirectories(dir.resolve("res"));
        try (OutputStream out = Files.newOutputStream(resources.resolve(BootstrapInjector.RESOURCE));
             JarOutputStream jar = new JarOutputStream(out)) {
            jar.flush();
        }
        try (URLClassLoader loader = new URLClassLoader(new URL[] {resources.toUri().toURL()}, null)) {
            assertFalse(BootstrapInjector.isOnBootstrap());
            assertTrue(BootstrapInjector.inject(instrumentation, loader).toString().endsWith(".jar"));
        }
        assertEquals(1, appended.size());
    }

    @Test
    void injectorFailsClearlyWhenResourceIsMissing() throws IOException {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            assertThrows(IllegalStateException.class, () -> BootstrapInjector.extract(empty));
        }
    }
}
