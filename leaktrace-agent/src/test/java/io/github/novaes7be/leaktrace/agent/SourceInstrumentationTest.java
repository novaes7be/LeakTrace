package io.github.novaes7be.leaktrace.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkPolicy;
import io.github.novaes7be.leaktrace.engine.TaintEngine;
import java.lang.instrument.Instrumentation;
import java.util.List;
import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.agent.builder.ResettableClassFileTransformer;
import net.bytebuddy.dynamic.ClassFileLocator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Instrumenta as classes de {@code testapp} nesta JVM. Elas só são carregadas por reflexão,
 * depois da instalação, para passarem pelo transformer.
 */
class SourceInstrumentationTest {

    private static final String APP = "io.github.novaes7be.leaktrace.testapp.";
    private static final TaintEngine ENGINE = new TaintEngine();
    private static Instrumentation instrumentation;
    private static ResettableClassFileTransformer transformer;

    @BeforeAll
    static void install() {
        instrumentation = ByteBuddyAgent.install();
        LeakTraceBridge.install(ENGINE, List.of(), FakeSinkPolicy.defaults(), events -> { });
        transformer = Installer.installSources(instrumentation, ClassFileLocator.NoOp.INSTANCE);
    }

    @AfterAll
    static void uninstall() {
        transformer.reset(instrumentation, net.bytebuddy.agent.builder.AgentBuilder.RedefinitionStrategy.DISABLED);
        LeakTraceBridge.uninstall();
    }

    @Test
    void recordComponentIsMarkedByCanonicalConstructorAndAccessorKeepsOrigin() throws Exception {
        Class<?> type = Class.forName(APP + "SampleCustomer");
        String cpf = new String("111.444.777-35");
        Object customer = type.getConstructor(String.class, String.class).newInstance("Ana", cpf);

        TaintInfo info = ENGINE.lookup(cpf).orElseThrow();
        assertEquals(SensitiveType.CPF, info.type());
        assertEquals(Action.MASK, info.action());
        assertEquals(APP + "SampleCustomer#cpf", info.origin().identifier());
        assertEquals(cpf, type.getMethod("cpf").invoke(customer));
        assertEquals(info, ENGINE.lookup(cpf).orElseThrow());
        assertTrue(ENGINE.lookup(type.getMethod("name").invoke(customer)).isEmpty());
    }

    @Test
    void constructorMethodParameterAndReturnAreMarked() throws Exception {
        Class<?> type = Class.forName(APP + "SampleService");
        String token = new String("tok-teste-0000");
        Object service = type.getConstructor(String.class).newInstance(token);
        char[] password = "senha-teste".toCharArray();
        type.getMethod("login", String.class, char[].class).invoke(service, "demo", password);
        Object apiKey = type.getMethod("apiKey", String.class).invoke(service, "0000");

        assertEquals(Action.BLOCK, ENGINE.lookup(token).orElseThrow().action());
        assertEquals(APP + "SampleService#token", ENGINE.lookup(token).orElseThrow().origin().identifier());
        assertEquals(APP + "SampleService#login.password",
            ENGINE.lookup(password).orElseThrow().origin().identifier());
        assertEquals(SensitiveType.API_KEY, ENGINE.lookup(apiKey).orElseThrow().type());
    }

    @Test
    void ignoreAndNonTextParametersAreNotMarked() throws Exception {
        Class<?> type = Class.forName(APP + "SampleService");
        Object service = type.getConstructor(String.class).newInstance(new String("tok-teste-0001"));
        String cpf = new String("529.982.247-25");
        Object other = new Object();
        type.getMethod("ignored", String.class).invoke(service, cpf);
        type.getMethod("notText", Object.class).invoke(service, other);

        assertTrue(ENGINE.lookup(cpf).isEmpty());
        assertTrue(ENGINE.lookup(other).isEmpty());
    }

    @Test
    void classLevelIgnoreFiltersByType() throws Exception {
        String cpf = new String("111.444.777-35");
        String email = new String("ana@example.test");
        Class.forName(APP + "IgnoredService").getConstructor(String.class, String.class).newInstance(cpf, email);

        assertTrue(ENGINE.lookup(cpf).isEmpty());
        assertEquals(SensitiveType.EMAIL, ENGINE.lookup(email).orElseThrow().type());
    }
}
