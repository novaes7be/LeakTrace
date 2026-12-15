package io.github.novaes7be.leaktrace.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.core.config.AllowlistEntry;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class YamlConfigTest {

    private static final String FULL = """
        leaktrace:
          alert-only: true
          minimum-severity: medium
          rules:
            - id: br.cpf
              severity: CRITICAL
              action: BLOCK
            - id: card.luhn
              enabled: false
          allowlist:
            - rule-id: br.cpf
              location-pattern: com.acme.audit.*
              reason: logger de auditoria já mascara
            - location-pattern: com.acme.Legacy#*
              reason: legado
        """;

    @TempDir
    Path dir;

    @Test
    void readsEveryKey() throws Exception {
        LeakTraceConfig config = YamlConfig.parse(new StringReader(FULL));

        assertTrue(config.alertOnly());
        assertEquals(Severity.MEDIUM, config.minimumSeverity());
        assertEquals(List.of(
            new RuleConfig("br.cpf", true, Optional.of(Severity.CRITICAL), Optional.of(Action.BLOCK)),
            new RuleConfig("card.luhn", false, Optional.empty(), Optional.empty())), config.rules());
        assertEquals(List.of(
            new AllowlistEntry(Optional.of("br.cpf"), "com.acme.audit.*", "logger de auditoria já mascara"),
            new AllowlistEntry(Optional.empty(), "com.acme.Legacy#*", "legado")), config.allowlist());
    }

    @Test
    void rootKeyIsOptionalAndEmptyMeansDefaults() throws Exception {
        assertEquals(Severity.HIGH, YamlConfig.parse(new StringReader("minimum-severity: HIGH")).minimumSeverity());
        assertEquals(LeakTraceConfig.defaults(), YamlConfig.parse(new StringReader("")));
        assertEquals(LeakTraceConfig.defaults(), YamlConfig.parse(new StringReader("leaktrace:\n")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "leaktrace: [1, 2",
        "alert-only: talvez",
        "minimum-severity: ALTA",
        "minimum-severty: HIGH",
        "rules: br.cpf",
        "rules:\n  - severity: HIGH",
        "rules:\n  - id: br.cpf\n  - id: br.cpf",
        "rules:\n  - id: br.cpf\n    action: APAGAR",
        "allowlist:\n  - location-pattern: com.acme.*",
        "allowlist:\n  - location-pattern: com.acme.*\n    reason: x\n    extra: y",
        "alert-only: true\nalert-only: false",
        "!!java.io.File [/tmp]",
        "- só\n- uma lista",
        "1: um",
    })
    void invalidContentIsRejected(String yaml) {
        assertThrows(YamlConfig.InvalidConfigException.class, () -> YamlConfig.parse(new StringReader(yaml)));
    }

    @Test
    void messageNamesTheKeyNotTheValue() {
        YamlConfig.InvalidConfigException error = assertThrows(YamlConfig.InvalidConfigException.class,
            () -> YamlConfig.parse(new StringReader("rules:\n  - id: br.cpf\n    action: segredo-123")));

        assertTrue(error.getMessage().contains("rules[].action"), error.getMessage());
        assertFalse(error.getMessage().contains("segredo-123"), error.getMessage());
    }

    @Test
    void configArgumentLoadsTheFileAndExplicitArgumentsWin() throws Exception {
        Files.writeString(dir.resolve("custom.yml"), FULL);
        List<String> warnings = new ArrayList<>();

        LeakTraceConfig config = AgentArgs.load("config=custom.yml,minSeverity=LOW", dir, warnings::add);

        assertTrue(config.alertOnly());
        assertEquals(Severity.LOW, config.minimumSeverity());
        assertEquals(2, config.rules().size());
        assertEquals(List.of(), warnings);
    }

    @Test
    void defaultFileInTheWorkingDirectoryIsUsed() throws Exception {
        Files.writeString(dir.resolve(AgentArgs.DEFAULT_FILE), "minimum-severity: HIGH");

        assertEquals(Severity.HIGH, AgentArgs.load(null, dir, message -> { }).minimumSeverity());
    }

    @Test
    void noFileMeansDefaultsWithoutWarning() {
        List<String> warnings = new ArrayList<>();

        assertEquals(LeakTraceConfig.defaults(), AgentArgs.load("", dir, warnings::add));
        assertEquals(List.of(), warnings);
    }

    @Test
    void missingConfiguredFileWarnsAndUsesDefaults() {
        List<String> warnings = new ArrayList<>();

        LeakTraceConfig config = AgentArgs.load("config=nao-existe.yml,alertOnly=true", dir, warnings::add);

        assertTrue(config.alertOnly());
        assertEquals(List.of(), config.rules());
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("não encontrado"), warnings.get(0));
    }

    @Test
    void invalidFileWarnsAndUsesDefaults() throws Exception {
        Files.writeString(dir.resolve("bad.yml"), "rules: [");
        List<String> warnings = new ArrayList<>();

        assertEquals(LeakTraceConfig.defaults(), AgentArgs.load("config=bad.yml", dir, warnings::add));
        assertTrue(warnings.get(0).contains("YAML malformado"), warnings.toString());
    }

    @Test
    void oversizedFileIsRejected() throws Exception {
        Path big = dir.resolve("big.yml");
        Files.writeString(big, "#" + "x".repeat(1 << 20));

        assertThrows(YamlConfig.InvalidConfigException.class, () -> YamlConfig.read(big));
    }
}
