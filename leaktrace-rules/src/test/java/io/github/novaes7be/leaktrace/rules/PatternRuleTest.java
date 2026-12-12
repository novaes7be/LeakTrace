package io.github.novaes7be.leaktrace.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** A busca por sequências de dígitos e separadores acha o mesmo que a regex no texto inteiro. */
class PatternRuleTest {

    private static final String ALPHABET = "0123456789012345678901234567890123456789.-/ ax;=";
    private static final List<String> SEEDS = List.of("111.444.777-35", "52998224725", "11.222.333/0001-81",
        "4111 1111 1111 1111", "5555-5555-5555-4444", "378282246310005");

    @Test
    void runScanMatchesWholeTextScan() {
        Random random = new Random(7);
        int matches = 0;
        for (PatternRule rule : List.of(new CpfRule(), new CnpjRule(), new CardRule())) {
            for (int round = 0; round < 3000; round++) {
                StringBuilder text = new StringBuilder();
                for (int piece = random.nextInt(4); piece >= 0; piece--) {
                    if (random.nextInt(3) == 0) {
                        text.append(SEEDS.get(random.nextInt(SEEDS.size())));
                    }
                    for (int i = random.nextInt(30); i > 0; i--) {
                        text.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
                    }
                }
                List<?> expected = rule.findWholeText(text);
                assertEquals(expected, rule.find(text), rule.id() + ": " + text);
                matches += expected.size();
            }
        }
        assertTrue(matches > 300, "poucos achados: " + matches);
    }
}
