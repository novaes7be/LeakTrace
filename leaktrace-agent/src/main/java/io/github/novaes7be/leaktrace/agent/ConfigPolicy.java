package io.github.novaes7be.leaktrace.agent;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.rule.Rule;
import io.github.novaes7be.leaktrace.core.sink.SinkPolicy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** {@link SinkPolicy} a partir da configuração (ADR-004). Imutável. */
final class ConfigPolicy implements SinkPolicy {

    private final List<Rule> rules;
    private final boolean alertOnly;
    private final Map<String, RuleConfig> overrides = new HashMap<>();
    private final Map<String, Rule> byId = new HashMap<>();

    ConfigPolicy(LeakTraceConfig config, List<Rule> activeRules) {
        this.rules = List.copyOf(activeRules);
        this.alertOnly = config.alertOnly();
        config.rules().forEach(rule -> overrides.put(rule.id(), rule));
        activeRules.forEach(rule -> byId.put(rule.id(), rule));
    }

    @Override
    public List<Rule> rules() {
        return rules;
    }

    @Override
    public Action action(Origin origin, Action declared) {
        if (alertOnly) {
            return Action.ALERT;
        }
        if (origin.kind() == Origin.Kind.RULE) {
            RuleConfig override = overrides.get(origin.identifier());
            if (override != null && override.action().isPresent()) {
                return override.action().get();
            }
        }
        return declared;
    }

    @Override
    public Severity severity(Origin origin, SensitiveType type) {
        if (origin.kind() == Origin.Kind.RULE) {
            RuleConfig override = overrides.get(origin.identifier());
            if (override != null && override.severity().isPresent()) {
                return override.severity().get();
            }
            Rule rule = byId.get(origin.identifier());
            if (rule != null) {
                return rule.defaultSeverity();
            }
        }
        return SinkPolicy.defaultSeverity(type);
    }
}
