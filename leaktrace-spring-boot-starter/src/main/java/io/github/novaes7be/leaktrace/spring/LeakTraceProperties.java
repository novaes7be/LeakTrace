package io.github.novaes7be.leaktrace.spring;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.core.config.AllowlistEntry;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Propriedades {@code leaktrace.*}, com os mesmos nomes da configuração do agente
 * ({@link LeakTraceConfig}). Nunca contêm valores de dados: só regras e locais.
 */
@ConfigurationProperties(prefix = "leaktrace")
public class LeakTraceProperties {

    /** Entrega esta configuração ao agente ao subir o contexto. Sem o agente, não tem efeito. */
    private boolean enabled = true;

    /** Só reporta: o agente nunca altera a saída da aplicação. */
    private boolean alertOnly;

    /** Eventos abaixo desta severidade são descartados antes dos reporters. */
    private Severity minimumSeverity = Severity.LOW;

    /** Ajustes por regra (id da regra, por exemplo br.cpf). */
    private List<Rule> rules = new ArrayList<>();

    /** Exceções conhecidas: achados cujo call site casa são descartados. */
    private List<Allowlist> allowlist = new ArrayList<>();

    /** Converte para o contrato do core; valida (ex.: regra duplicada) e lança se inválido. */
    public LeakTraceConfig toConfig() {
        return new LeakTraceConfig(
            rules.stream().map(Rule::toConfig).toList(),
            allowlist.stream().map(Allowlist::toConfig).toList(),
            alertOnly, minimumSeverity);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isAlertOnly() {
        return alertOnly;
    }

    public void setAlertOnly(boolean alertOnly) {
        this.alertOnly = alertOnly;
    }

    public Severity getMinimumSeverity() {
        return minimumSeverity;
    }

    public void setMinimumSeverity(Severity minimumSeverity) {
        this.minimumSeverity = minimumSeverity;
    }

    public List<Rule> getRules() {
        return rules;
    }

    public void setRules(List<Rule> rules) {
        this.rules = rules;
    }

    public List<Allowlist> getAllowlist() {
        return allowlist;
    }

    public void setAllowlist(List<Allowlist> allowlist) {
        this.allowlist = allowlist;
    }

    /** Ajuste de uma regra ({@code leaktrace.rules[n].*}). */
    public static class Rule {

        /** Id da regra (Rule#id), por exemplo br.cpf. */
        private String id;

        /** false desliga a regra. */
        private boolean enabled = true;

        /** Sobrescreve a severidade padrão da regra. */
        private Severity severity;

        /** Ação para achados desta regra (MASK, BLOCK ou ALERT). */
        private Action action;

        RuleConfig toConfig() {
            return new RuleConfig(id == null ? "" : id, enabled, Optional.ofNullable(severity),
                Optional.ofNullable(action));
        }

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public Severity getSeverity() {
            return severity;
        }

        public void setSeverity(Severity severity) {
            this.severity = severity;
        }

        public Action getAction() {
            return action;
        }

        public void setAction(Action action) {
            this.action = action;
        }
    }

    /** Exceção conhecida ({@code leaktrace.allowlist[n].*}). */
    public static class Allowlist {

        /** Restringe a uma regra; vazio vale para todas. */
        private String ruleId;

        /** Glob sobre classe#metodo do call site, por exemplo com.acme.audit.*. */
        private String locationPattern;

        /** Justificativa (obrigatória). */
        private String reason;

        AllowlistEntry toConfig() {
            return new AllowlistEntry(Optional.ofNullable(ruleId).filter(id -> !id.isBlank()),
                locationPattern == null ? "" : locationPattern, reason == null ? "" : reason);
        }

        public String getRuleId() {
            return ruleId;
        }

        public void setRuleId(String ruleId) {
            this.ruleId = ruleId;
        }

        public String getLocationPattern() {
            return locationPattern;
        }

        public void setLocationPattern(String locationPattern) {
            this.locationPattern = locationPattern;
        }

        public String getReason() {
            return reason;
        }

        public void setReason(String reason) {
            this.reason = reason;
        }
    }
}
