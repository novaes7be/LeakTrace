package io.github.novaes7be.leaktrace.spring;

import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Traduz {@code leaktrace.*} para {@link LeakTraceConfig} e a entrega ao agente. Não instrumenta
 * nada: a detecção é do agente ({@code -javaagent}). Desligue com {@code leaktrace.enabled=false}.
 */
@AutoConfiguration
@EnableConfigurationProperties(LeakTraceProperties.class)
@ConditionalOnProperty(prefix = "leaktrace", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LeakTraceAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public LeakTraceConfig leakTraceConfig(LeakTraceProperties properties) {
        return properties.toConfig();
    }

    @Bean
    @ConditionalOnMissingBean
    public LeakTraceAgentConfigurer leakTraceAgentConfigurer(LeakTraceConfig config) {
        return new LeakTraceAgentConfigurer(config);
    }
}
