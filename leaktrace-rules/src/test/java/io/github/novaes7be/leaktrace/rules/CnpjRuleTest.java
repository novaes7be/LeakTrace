package io.github.novaes7be.leaktrace.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** CNPJs sintéticos, válidos só pelo algoritmo. */
class CnpjRuleTest {

    private final CnpjRule rule = new CnpjRule();

    @ParameterizedTest
    @ValueSource(strings = {
        "11.222.333/0001-81", "11222333000181", "empresa 11.222.333/0001-81.",
        "11222333/0001-81", "11.222.3330001-81", "cnpj=11222333000181;",
        "45.723.174/0001-10", "45723174000110", "[45.723.174/0001-10]",
        "11.444.777/0001-61", "11444777000161"
    })
    void findsValidCnpj(String text) {
        assertEquals(1, rule.find(text).size(), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "11.222.333/0001-82", "11222333000180", "00.000.000/0000-00", "11111111111111",
        "1122233300018", "112223330001810", "11.222.333/0001", "", "texto sem número",
        "111.444.777-35"
    })
    void rejectsInvalidCnpj(String text) {
        assertTrue(rule.find(text).isEmpty(), text);
    }

    @Test
    void metadataAndMask() {
        assertEquals("br.cnpj", rule.id());
        assertEquals(SensitiveType.CNPJ, rule.type());
        assertEquals("**.***.***/****-81", rule.mask("11.222.333/0001-81"));
        assertEquals("**.***.***/****-**", rule.mask(""));
    }
}
