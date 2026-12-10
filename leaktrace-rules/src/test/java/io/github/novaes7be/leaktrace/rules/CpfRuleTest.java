package io.github.novaes7be.leaktrace.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.core.rule.Match;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/** CPFs sintéticos: válidos pelo algoritmo, gerados para teste, sem pessoa real associada. */
class CpfRuleTest {

    private final CpfRule rule = new CpfRule();

    @ParameterizedTest
    @ValueSource(strings = {
        "111.444.777-35", "11144477735", "529.982.247-25", "52998224725",
        "cpf=111.444.777-35;", "cliente 529.982.247-25 ok", "(11144477735)",
        "111444777-35", "111.444.77735", "x:529.982.24725",
        "123.456.789-09", "12345678909"
    })
    void findsValidCpf(String text) {
        List<Match> found = rule.find(text);
        assertEquals(1, found.size(), text);
        assertEquals(11, Digits.of(text.subSequence(found.get(0).start(), found.get(0).end())).length);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "111.444.777-36", "11144477734", "000.000.000-00", "11111111111", "99999999999",
        "1114447773", "111444777350", "0111444777350", "111.444.777", "telefone 1199998888",
        "", "sem números", "111-444-777-35", "529.982.247-2"
    })
    void rejectsInvalidCpf(String text) {
        assertTrue(rule.find(text).isEmpty(), text);
    }

    @Test
    void findsSeveralInOrder() {
        List<Match> found = rule.find("a 111.444.777-35 b 52998224725 c");
        assertEquals(List.of(new Match(2, 16), new Match(19, 30)), found);
        assertTrue(rule.find(null).isEmpty());
    }

    @Test
    void maskKeepsOnlyLastTwoDigits() {
        assertEquals("***.***.***-35", rule.mask("111.444.777-35"));
        assertEquals("***.***.***-25", rule.mask("52998224725"));
        assertEquals("***.***.***-**", rule.mask("x"));
        assertFalse(rule.mask("111.444.777-35").contains("444"));
        assertEquals("CpfRule[br.cpf]", rule.toString());
    }
}
