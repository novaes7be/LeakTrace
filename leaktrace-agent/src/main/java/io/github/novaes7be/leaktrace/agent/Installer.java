package io.github.novaes7be.leaktrace.agent;

import static net.bytebuddy.matcher.ElementMatchers.declaresMethod;
import static net.bytebuddy.matcher.ElementMatchers.hasDescriptor;
import static net.bytebuddy.matcher.ElementMatchers.hasParameters;
import static net.bytebuddy.matcher.ElementMatchers.hasSuperType;
import static net.bytebuddy.matcher.ElementMatchers.isAbstract;
import static net.bytebuddy.matcher.ElementMatchers.isAnnotatedWith;
import static net.bytebuddy.matcher.ElementMatchers.isConstructor;
import static net.bytebuddy.matcher.ElementMatchers.isInterface;
import static net.bytebuddy.matcher.ElementMatchers.isSynthetic;
import static net.bytebuddy.matcher.ElementMatchers.named;
import static net.bytebuddy.matcher.ElementMatchers.nameStartsWith;
import static net.bytebuddy.matcher.ElementMatchers.not;
import static net.bytebuddy.matcher.ElementMatchers.whereAny;

import io.github.novaes7be.leaktrace.agent.advice.ConstructorSinkAdvice;
import io.github.novaes7be.leaktrace.agent.advice.PointIndex;
import io.github.novaes7be.leaktrace.agent.advice.SinkAdvice;
import io.github.novaes7be.leaktrace.agent.advice.SinkIndex;
import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import io.github.novaes7be.leaktrace.annotations.Sensitive;
import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import java.lang.instrument.Instrumentation;
import java.util.List;
import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.agent.builder.ResettableClassFileTransformer;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.dynamic.ClassFileLocator;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.description.type.TypeDescription;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.matcher.ElementMatcher;
import net.bytebuddy.utility.JavaModule;

/** Instala as transformações do ByteBuddy. Erros de transformação viram contador na ponte. */
final class Installer {

    private static final String BASE = "io.github.novaes7be.leaktrace.";

    private Installer() {
    }

    /**
     * Fontes: parâmetros e retornos {@code @Sensitive} em classes carregadas daqui em diante.
     *
     * @param bootstrapClasses localizador das classes do bootstrap jar (ver {@link #locations})
     */
    static ResettableClassFileTransformer installSources(Instrumentation instrumentation,
                                                         ClassFileLocator bootstrapClasses) {
        return new AgentBuilder.Default()
            .with(AgentBuilder.RedefinitionStrategy.DISABLED)
            .with(locations(bootstrapClasses))
            .with(ErrorListener.INSTANCE)
            .ignore(ownClasses().or(isSynthetic()).or(nameStartsWith("java.")).or(nameStartsWith("jdk."))
                .or(nameStartsWith("sun.")).or(nameStartsWith("com.sun.")))
            .type(declaresMethod(hasParameters(whereAny(isAnnotatedWith(Sensitive.class)))
                .or(isAnnotatedWith(Sensitive.class))))
            .transform(new SourceTransformer())
            .installOn(instrumentation);
    }

    /**
     * Sinks: cada {@link InterceptionPoint} de cada sink, inclusive em classes já carregadas
     * (retransformação sem mudar o formato da classe, necessário para {@code Throwable}). O índice
     * do sink é a posição em {@code sinks}, a mesma lista instalada na ponte.
     */
    static ResettableClassFileTransformer installSinks(Instrumentation instrumentation, List<Sink> sinks,
                                                       ClassFileLocator bootstrapClasses) {
        AgentBuilder builder = new AgentBuilder.Default()
            .disableClassFormatChanges()
            .with(locations(bootstrapClasses))
            .with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
            .with(AgentBuilder.InitializationStrategy.NoOp.INSTANCE)
            .with(AgentBuilder.TypeStrategy.Default.REDEFINE)
            .with(ErrorListener.INSTANCE)
            .ignore(ownClasses().or(isSynthetic()));
        for (int sink = 0; sink < sinks.size(); sink++) {
            List<InterceptionPoint> points = sinks.get(sink).interceptionPoints();
            for (int point = 0; point < points.size(); point++) {
                InterceptionPoint target = points.get(point);
                ElementMatcher.Junction<MethodDescription> method = methodMatcher(target);
                Advice advice = Advice.withCustomMapping()
                    .bind(SinkIndex.class, sink)
                    .bind(PointIndex.class, point)
                    .to(targetsConstructor(target) ? ConstructorSinkAdvice.class : SinkAdvice.class);
                builder = builder.type(typeMatcher(target))
                    .transform((type, description, loader, module, domain) -> type.visit(advice.on(method)));
            }
        }
        return builder.installOn(instrumentation);
    }

    /**
     * Onde o ByteBuddy lê arquivos de classe. Recursos de um jar anexado ao bootstrap não são
     * visíveis por {@code getResource}; sem o fallback, anotações como {@code @Sensitive} não são
     * resolvidas e o ByteBuddy as descarta em silêncio.
     */
    static AgentBuilder.LocationStrategy locations(ClassFileLocator bootstrapClasses) {
        return AgentBuilder.LocationStrategy.ForClassLoader.STRONG.withFallbackTo(bootstrapClasses);
    }

    static ElementMatcher.Junction<TypeDescription> typeMatcher(InterceptionPoint point) {
        return point.matchSubtypes()
            ? hasSuperType(named(point.className())).and(not(isInterface()))
            : named(point.className());
    }

    static ElementMatcher.Junction<MethodDescription> methodMatcher(InterceptionPoint point) {
        ElementMatcher.Junction<MethodDescription> method = targetsConstructor(point)
            ? isConstructor()
            : named(point.methodName());
        method = method.and(not(isAbstract()));
        return point.descriptor().isPresent() ? method.and(hasDescriptor(point.descriptor().get())) : method;
    }

    private static boolean targetsConstructor(InterceptionPoint point) {
        return point.methodName().equals("<init>");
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

    /**
     * Conta erros de transformação sem nunca propagá-los. Com {@code -Dleaktrace.debug=true},
     * também registra cada transformação e erro (só nomes de classe, nunca dados).
     */
    enum ErrorListener implements AgentBuilder.Listener {
        INSTANCE;

        private static final boolean DEBUG = Boolean.getBoolean("leaktrace.debug");

        @Override
        public void onDiscovery(String typeName, ClassLoader loader, JavaModule module, boolean loaded) {
        }

        @Override
        public void onTransformation(TypeDescription type, ClassLoader loader, JavaModule module, boolean loaded,
                                     DynamicType dynamicType) {
            if (DEBUG) {
                AgentLog.warn("instrumentada: " + type.getName());
            }
        }

        @Override
        public void onIgnored(TypeDescription type, ClassLoader loader, JavaModule module, boolean loaded) {
        }

        @Override
        public void onError(String typeName, ClassLoader loader, JavaModule module, boolean loaded,
                            Throwable error) {
            LeakTraceBridge.recordError();
            if (DEBUG) {
                AgentLog.warn("erro ao instrumentar " + typeName + ": " + error);
            }
        }

        @Override
        public void onComplete(String typeName, ClassLoader loader, JavaModule module, boolean loaded) {
        }
    }
}
