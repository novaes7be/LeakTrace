package io.github.novaes7be.leaktrace.agent;

import static net.bytebuddy.matcher.ElementMatchers.declaresMethod;
import static net.bytebuddy.matcher.ElementMatchers.hasParameters;
import static net.bytebuddy.matcher.ElementMatchers.isAnnotatedWith;
import static net.bytebuddy.matcher.ElementMatchers.isSynthetic;
import static net.bytebuddy.matcher.ElementMatchers.nameStartsWith;
import static net.bytebuddy.matcher.ElementMatchers.whereAny;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import io.github.novaes7be.leaktrace.annotations.Sensitive;
import java.lang.instrument.Instrumentation;
import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.agent.builder.ResettableClassFileTransformer;
import net.bytebuddy.description.type.TypeDescription;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.matcher.ElementMatcher;
import net.bytebuddy.utility.JavaModule;

/** Instala as transformações do ByteBuddy. Erros de transformação viram contador na ponte. */
final class Installer {

    private static final String BASE = "io.github.novaes7be.leaktrace.";

    private Installer() {
    }

    /** Fontes: parâmetros e retornos {@code @Sensitive} em classes carregadas daqui em diante. */
    static ResettableClassFileTransformer installSources(Instrumentation instrumentation) {
        return new AgentBuilder.Default()
            .with(AgentBuilder.RedefinitionStrategy.DISABLED)
            .with(ErrorListener.INSTANCE)
            .ignore(ownClasses().or(isSynthetic()).or(nameStartsWith("java.")).or(nameStartsWith("jdk."))
                .or(nameStartsWith("sun.")).or(nameStartsWith("com.sun.")))
            .type(declaresMethod(hasParameters(whereAny(isAnnotatedWith(Sensitive.class)))
                .or(isAnnotatedWith(Sensitive.class))))
            .transform(new SourceTransformer())
            .installOn(instrumentation);
    }

    /** Classes do próprio agente; o demo ({@code leaktrace.demo}) fica de fora de propósito. */
    static ElementMatcher.Junction<TypeDescription> ownClasses() {
        ElementMatcher.Junction<TypeDescription> own = nameStartsWith(BASE + "shaded.");
        for (String module : new String[] {"annotations.", "core.", "engine.", "agent.", "rules.", "sinks.",
            "reporter."}) {
            own = own.or(nameStartsWith(BASE + module));
        }
        return own;
    }

    /** Conta erros de transformação sem nunca propagá-los. */
    enum ErrorListener implements AgentBuilder.Listener {
        INSTANCE;

        @Override
        public void onDiscovery(String typeName, ClassLoader loader, JavaModule module, boolean loaded) {
        }

        @Override
        public void onTransformation(TypeDescription type, ClassLoader loader, JavaModule module, boolean loaded,
                                     DynamicType dynamicType) {
        }

        @Override
        public void onIgnored(TypeDescription type, ClassLoader loader, JavaModule module, boolean loaded) {
        }

        @Override
        public void onError(String typeName, ClassLoader loader, JavaModule module, boolean loaded,
                            Throwable error) {
            LeakTraceBridge.recordError();
        }

        @Override
        public void onComplete(String typeName, ClassLoader loader, JavaModule module, boolean loaded) {
        }
    }
}
