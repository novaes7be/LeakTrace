package io.github.novaes7be.leaktrace.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.report.Reporter;
import io.github.novaes7be.leaktrace.core.rule.Rule;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ComponentsTest {

    private final ClassLoader loader = getClass().getClassLoader();

    @Test
    void discoversAllModulesThroughServiceLoader() {
        Components components = Components.load(loader);

        assertEquals(List.of("br.cnpj", "br.cpf", "card.pan"), components.rules().stream().map(Rule::id).toList());
        assertEquals(List.of("exception.message", "http.header", "http.jackson", "http.servlet", "log.slf4j"),
            components.sinks().stream().map(Sink::id).toList());
        assertEquals(List.of("json", "sarif", "terminal"), components.reporters().stream().map(Reporter::id).toList());
    }

    @Test
    void disabledRulesAreLeftOut() {
        LeakTraceConfig config = new LeakTraceConfig(
            List.of(new RuleConfig("br.cnpj", false, Optional.empty(), Optional.empty()), RuleConfig.enabled("br.cpf")),
            List.of(), false, Severity.LOW);

        Components components = Components.load(loader);

        assertEquals(List.of("br.cpf", "card.pan"), components.activeRules(config).stream().map(Rule::id).toList());
        assertEquals(3, components.activeRules(LeakTraceConfig.defaults()).size());
        assertTrue(Components.isEnabled(config, "nao.configurada"));
        components.reporters().forEach(Reporter::close);
    }
}
