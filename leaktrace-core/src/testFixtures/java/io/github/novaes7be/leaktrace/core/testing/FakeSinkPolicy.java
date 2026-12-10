package io.github.novaes7be.leaktrace.core.testing;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.rule.Rule;
import io.github.novaes7be.leaktrace.core.sink.SinkPolicy;
import java.util.List;

/**
 * {@link SinkPolicy} simples: sem overrides de configuração, com {@code alertOnly} opcional.
 *
 * @param rules     regras ativas
 * @param alertOnly se {@code true}, toda ação vira ALERT
 */
public record FakeSinkPolicy(List<Rule> rules, boolean alertOnly) implements SinkPolicy {

    public FakeSinkPolicy {
        rules = List.copyOf(rules);
    }

    /** Sem regras, ações como declaradas. */
    public static FakeSinkPolicy defaults() {
        return new FakeSinkPolicy(List.of(), false);
    }

    public FakeSinkPolicy withRules(Rule... newRules) {
        return new FakeSinkPolicy(List.of(newRules), alertOnly);
    }

    public FakeSinkPolicy withAlertOnly() {
        return new FakeSinkPolicy(rules, true);
    }

    @Override
    public Action action(Origin origin, Action declared) {
        return alertOnly ? Action.ALERT : declared;
    }

    @Override
    public Severity severity(Origin origin, SensitiveType type) {
        if (origin.kind() == Origin.Kind.RULE) {
            for (Rule rule : rules) {
                if (rule.id().equals(origin.identifier())) {
                    return rule.defaultSeverity();
                }
            }
        }
        return SinkPolicy.defaultSeverity(type);
    }
}
