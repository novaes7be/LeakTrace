package io.github.novaes7be.leaktrace.agent;

import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.report.Reporter;
import io.github.novaes7be.leaktrace.core.rule.Rule;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.ServiceLoader;
import java.util.function.Function;

/**
 * Regras, sinks e reporters descobertos via {@link ServiceLoader}, em ordem de id. Um provedor
 * que falha ao carregar é ignorado com aviso; regras desligadas na configuração ficam de fora.
 */
record Components(List<Rule> rules, List<Sink> sinks, List<Reporter> reporters) {

    Components {
        rules = List.copyOf(rules);
        sinks = List.copyOf(sinks);
        reporters = List.copyOf(reporters);
    }

    static Components load(LeakTraceConfig config, ClassLoader loader) {
        List<Rule> rules = new ArrayList<>();
        for (Rule rule : load(Rule.class, loader, Rule::id)) {
            if (isEnabled(config, rule.id())) {
                rules.add(rule);
            }
        }
        return new Components(rules, load(Sink.class, loader, Sink::id), load(Reporter.class, loader, Reporter::id));
    }

    static boolean isEnabled(LeakTraceConfig config, String ruleId) {
        for (RuleConfig rule : config.rules()) {
            if (rule.id().equals(ruleId)) {
                return rule.enabled();
            }
        }
        return true;
    }

    private static <T> List<T> load(Class<T> type, ClassLoader loader, Function<T, String> id) {
        List<T> found = new ArrayList<>();
        for (ServiceLoader.Provider<T> provider : ServiceLoader.load(type, loader).stream().toList()) {
            try {
                found.add(provider.get());
            } catch (Throwable error) {
                AgentLog.warn(type.getSimpleName() + " ignorado: " + provider.type().getName());
            }
        }
        found.sort(Comparator.comparing(id));
        return found;
    }
}
