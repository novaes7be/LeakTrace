package io.github.novaes7be.leaktrace.spring;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.core.config.AllowlistEntry;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkPolicy;
import io.github.novaes7be.leaktrace.engine.TaintEngine;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class LeakTraceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(LeakTraceAutoConfiguration.class));

    @AfterEach
    void uninstall() {
        LeakTraceBridge.uninstall();
    }

    @Test
    void defaultsWithoutAgentDoNothing() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(LeakTraceConfig.class);
            assertThat(context.getBean(LeakTraceConfig.class)).isEqualTo(LeakTraceConfig.defaults());
            assertThat(context.getBean(LeakTraceAgentConfigurer.class).status())
                .isEqualTo(LeakTraceAgentConfigurer.Status.AGENT_NOT_ACTIVE);
        });
    }

    @Test
    void propertiesMapToTheCoreConfigWithYamlNames() {
        runner.withPropertyValues(
                "leaktrace.alert-only=true",
                "leaktrace.minimum-severity=high",
                "leaktrace.rules[0].id=br.cnpj",
                "leaktrace.rules[0].enabled=false",
                "leaktrace.rules[1].id=br.cpf",
                "leaktrace.rules[1].severity=CRITICAL",
                "leaktrace.rules[1].action=BLOCK",
                "leaktrace.allowlist[0].location-pattern=com.acme.audit.*",
                "leaktrace.allowlist[0].reason=auditoria exige o valor",
                "leaktrace.allowlist[1].rule-id=br.cpf",
                "leaktrace.allowlist[1].location-pattern=*#export",
                "leaktrace.allowlist[1].reason=exportação controlada")
            .run(context -> assertThat(context.getBean(LeakTraceConfig.class)).isEqualTo(new LeakTraceConfig(
                List.of(new RuleConfig("br.cnpj", false, Optional.empty(), Optional.empty()),
                    new RuleConfig("br.cpf", true, Optional.of(Severity.CRITICAL), Optional.of(Action.BLOCK))),
                List.of(new AllowlistEntry(Optional.empty(), "com.acme.audit.*", "auditoria exige o valor"),
                    new AllowlistEntry(Optional.of("br.cpf"), "*#export", "exportação controlada")),
                true, Severity.HIGH)));
    }

    @Test
    void configurationReachesAnActiveAgent() {
        AtomicReference<LeakTraceConfig> received = new AtomicReference<>();
        LeakTraceBridge.install(new TaintEngine(), List.of(), FakeSinkPolicy.defaults(), events -> { });
        LeakTraceBridge.onReconfigure(received::set);

        runner.withPropertyValues("leaktrace.alert-only=true").run(context -> {
            assertThat(context.getBean(LeakTraceAgentConfigurer.class).status())
                .isEqualTo(LeakTraceAgentConfigurer.Status.APPLIED);
            assertThat(received.get()).isEqualTo(new LeakTraceConfig(List.of(), List.of(), true, Severity.LOW));
        });
    }

    @Test
    void disabledCreatesNothing() {
        runner.withPropertyValues("leaktrace.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(LeakTraceConfig.class);
            assertThat(context).doesNotHaveBean(LeakTraceAgentConfigurer.class);
        });
    }

    @Test
    void invalidConfigurationFailsTheStartup() {
        runner.withPropertyValues("leaktrace.rules[0].id=br.cpf", "leaktrace.rules[1].id=br.cpf")
            .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("leaktrace.allowlist[0].location-pattern=a.*")
            .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("leaktrace.rules[0].enabled=false")
            .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("leaktrace.minimum-severity=ALTA")
            .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void userConfigWins() {
        runner.withUserConfiguration(CustomConfig.class).run(context -> {
            assertThat(context.getBean(LeakTraceConfig.class).minimumSeverity()).isEqualTo(Severity.CRITICAL);
            assertThat(context.getBean(LeakTraceAgentConfigurer.class).config())
                .isSameAs(context.getBean(LeakTraceConfig.class));
        });
    }

    @Test
    void deliveryFailuresAreReportedNotThrown() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            assertThat(new LeakTraceAgentConfigurer(LeakTraceConfig.defaults(), empty,
                LeakTraceAgentConfigurer.BRIDGE).apply()).isEqualTo(LeakTraceAgentConfigurer.Status.AGENT_NOT_ACTIVE);
        }
        LeakTraceAgentConfigurer wrongApi = new LeakTraceAgentConfigurer(LeakTraceConfig.defaults(),
            getClass().getClassLoader(), "java.lang.String");
        assertThat(wrongApi.status()).isEqualTo(LeakTraceAgentConfigurer.Status.PENDING);
        wrongApi.afterPropertiesSet();
        assertThat(wrongApi.status()).isEqualTo(LeakTraceAgentConfigurer.Status.FAILED);
    }

    @Test
    void metadataForIdeAutocompletion() throws Exception {
        try (var in = getClass().getResourceAsStream("/META-INF/spring-configuration-metadata.json")) {
            assertThat(in).isNotNull();
            String metadata = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(metadata).contains("\"leaktrace.alert-only\"", "\"leaktrace.minimum-severity\"",
                "\"leaktrace.rules\"", "\"leaktrace.allowlist\"", "\"leaktrace.enabled\"");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomConfig {

        @Bean
        LeakTraceConfig customLeakTraceConfig() {
            return new LeakTraceConfig(List.of(), List.of(), false, Severity.CRITICAL);
        }
    }
}
