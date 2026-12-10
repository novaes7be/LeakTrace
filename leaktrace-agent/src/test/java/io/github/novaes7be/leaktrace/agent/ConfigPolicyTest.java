package io.github.novaes7be.leaktrace.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.testing.FakeRule;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ConfigPolicyTest {

    private final FakeRule rule = new FakeRule();
    private final Origin byRule = new Origin(Origin.Kind.RULE, rule.id(), CodeLocation.UNKNOWN);

    @Test
    void defaultsFollowDeclarationAndRule() {
        ConfigPolicy policy = new ConfigPolicy(LeakTraceConfig.defaults(), List.of(rule));

        assertEquals(List.of(rule), policy.rules());
        assertEquals(Action.BLOCK, policy.action(TestData.ORIGIN, Action.BLOCK));
        assertEquals(Action.MASK, policy.action(byRule, Action.MASK));
        assertEquals(rule.defaultSeverity(), policy.severity(byRule, SensitiveType.TOKEN));
        assertEquals(Severity.HIGH, policy.severity(TestData.ORIGIN, SensitiveType.CPF));
        Origin unknownRule = new Origin(Origin.Kind.RULE, "nao.existe", CodeLocation.UNKNOWN);
        assertEquals(Severity.CRITICAL, policy.severity(unknownRule, SensitiveType.PASSWORD));
    }

    @Test
    void ruleOverridesApplyOnlyToRuleOrigin() {
        RuleConfig override = new RuleConfig(rule.id(), true, Optional.of(Severity.LOW), Optional.of(Action.BLOCK));
        ConfigPolicy policy = new ConfigPolicy(
            new LeakTraceConfig(List.of(override), List.of(), false, Severity.LOW), List.of(rule));

        assertEquals(Action.BLOCK, policy.action(byRule, Action.MASK));
        assertEquals(Severity.LOW, policy.severity(byRule, SensitiveType.TOKEN));
        assertEquals(Action.MASK, policy.action(TestData.ORIGIN, Action.MASK));
    }

    @Test
    void alertOnlyWinsOverEverything() {
        RuleConfig override = new RuleConfig(rule.id(), true, Optional.empty(), Optional.of(Action.BLOCK));
        ConfigPolicy policy = new ConfigPolicy(
            new LeakTraceConfig(List.of(override), List.of(), true, Severity.LOW), List.of(rule));

        assertEquals(Action.ALERT, policy.action(byRule, Action.MASK));
        assertEquals(Action.ALERT, policy.action(TestData.ORIGIN, Action.BLOCK));
    }
}
