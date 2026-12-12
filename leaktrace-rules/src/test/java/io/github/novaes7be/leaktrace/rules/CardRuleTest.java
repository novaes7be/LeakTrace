package io.github.novaes7be.leaktrace.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Números de teste publicados pelas bandeiras; nenhum cartão real. */
class CardRuleTest {

    private final CardRule rule = new CardRule();

    @ParameterizedTest
    @ValueSource(strings = {
        "4111111111111111", "4111 1111 1111 1111", "4111-1111-1111-1111", "cartao=4111111111111111;",
        "5555555555554444", "5555 5555 5555 4444", "378282246310005", "3782 822463 10005",
        "6011111111111117", "4012888888881881", "3530111333300000", "4222222222222",
        "5105105105105100", "pagou com 4012 8888 8888 1881 ontem"
    })
    void findsValidPan(String text) {
        assertEquals(1, rule.find(text).size(), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "4111111111111112", "0000000000000000", "1111111111111111", "411111111111",
        "1765432100003", "7000000000000005", "9000000000000001",
        "41111111111111111111", "4111  1111 1111 1111", "4111_1111_1111_1111", "", "abc",
        "111.444.777-35"
    })
    void rejectsInvalidPan(String text) {
        assertTrue(rule.find(text).isEmpty(), text);
    }

    @Test
    void metadataAndMask() {
        assertEquals("card.pan", rule.id());
        assertEquals(SensitiveType.CREDIT_CARD, rule.type());
        assertEquals("**** 1111", rule.mask("4111 1111 1111 1111"));
        assertEquals("**** ****", rule.mask("12"));
    }
}
