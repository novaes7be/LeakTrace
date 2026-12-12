package io.github.novaes7be.leaktrace.rules;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.util.regex.Pattern;

/**
 * Número de cartão (PAN): 13 a 19 dígitos, separados ou não por espaço/hífen, com Luhn
 * obrigatório e primeiro dígito de 2 a 6 (bandeiras de pagamento pela ISO/IEC 7812: Visa, Mastercard,
 * Amex, Elo, Hipercard, Discover, JCB, Diners). Isso descarta timestamps em milissegundos e IDs
 * numéricos comuns em logs. Máscara: {@code **** NNNN} (só os 4 últimos, como o PCI DSS permite exibir).
 */
public final class CardRule extends PatternRule {

    public static final String ID = "card.pan";

    private static final Pattern CANDIDATE =
        Pattern.compile("(?<![0-9])[0-9](?:[ -]?[0-9]){12,18}(?![0-9])");

    public CardRule() {
        super(CANDIDATE, 13);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public SensitiveType type() {
        return SensitiveType.CREDIT_CARD;
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    boolean isValid(int[] d) {
        return d.length >= 13 && d.length <= 19 && d[0] >= 2 && d[0] <= 6 && !Digits.allSame(d) && Digits.luhn(d);
    }

    @Override
    public String mask(CharSequence value) {
        int[] digits = Digits.of(value);
        String last = digits.length >= 13 ? Digits.last(digits, 4) : "";
        return "**** " + (last.isEmpty() ? "****" : last);
    }
}
