package io.github.novaes7be.leaktrace.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.core.rule.Rule;
import java.time.Duration;
import java.util.List;
import java.util.ServiceLoader;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RulesSafetyTest {

    private static final List<Rule> RULES = List.of(new CpfRule(), new CnpjRule(), new CardRule());

    @Test
    void serviceLoaderRegistersAllRules() {
        List<String> ids = ServiceLoader.load(Rule.class).stream()
            .map(provider -> provider.get().id())
            .sorted()
            .collect(Collectors.toList());
        assertEquals(List.of("br.cnpj", "br.cpf", "card.pan"), ids);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1.", "1 ", "1-", "1/", "12.345-"})
    void adversarialInputOf100KbIsFast(String unit) {
        String text = unit.repeat(100 * 1024 / unit.length());
        for (Rule rule : RULES) {
            rule.find(text);
        }
        for (Rule rule : RULES) {
            assertTimeoutPreemptively(Duration.ofMillis(50), () -> rule.find(text), rule.id());
        }
    }

    @Test
    void digitsHelpers() {
        assertEquals(3, Digits.of("a1b2c3").length);
        assertTrue(Digits.allSame(new int[] {7, 7, 7}));
        assertEquals("", Digits.last(new int[] {1}, 2));
    }
}
