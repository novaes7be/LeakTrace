package io.github.novaes7be.leaktrace.agent;

import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.jar.JarFile;

/**
 * Extrai {@code leaktrace-bootstrap.jar} (recurso do jar do agente) e o anexa ao classloader de
 * bootstrap, para que a ponte e os contratos fiquem visíveis a todas as classes, inclusive as do
 * JDK.
 */
final class BootstrapInjector {

    static final String RESOURCE = "leaktrace-bootstrap.jar";
    static final String BRIDGE = "io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge";

    private BootstrapInjector() {
    }

    /** @return {@code true} se injetou; {@code false} se a ponte já estava no bootstrap */
    static boolean inject(Instrumentation instrumentation, ClassLoader agentLoader) throws IOException {
        if (isOnBootstrap()) {
            return false;
        }
        Path jar = extract(agentLoader);
        instrumentation.appendToBootstrapClassLoaderSearch(new JarFile(jar.toFile()));
        return true;
    }

    static boolean isOnBootstrap() {
        try {
            Class.forName(BRIDGE, false, null);
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        }
    }

    static Path extract(ClassLoader agentLoader) throws IOException {
        try (InputStream in = agentLoader.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " ausente do jar do agente");
            }
            Path file = Files.createTempFile("leaktrace-bootstrap-", ".jar");
            file.toFile().deleteOnExit();
            Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
            return file;
        }
    }
}
