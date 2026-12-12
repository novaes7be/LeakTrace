package io.github.novaes7be.leaktrace.rules;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.util.regex.Pattern;

/** CNPJ com ou sem pontuação, validado pelos dígitos verificadores. Máscara: {@code **.***.***}/{@code ****-NN}. */
public final class CnpjRule extends PatternRule {

    public static final String ID = "br.cnpj";

    private static final Pattern CANDIDATE = Pattern.compile(
        "(?<![0-9])[0-9]{2}\\.?[0-9]{3}\\.?[0-9]{3}/?[0-9]{4}-?[0-9]{2}(?![0-9])");
    private static final int[] FIRST = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int[] SECOND = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

    public CnpjRule() {
        super(CANDIDATE, 14);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public SensitiveType type() {
        return SensitiveType.CNPJ;
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    boolean isValid(int[] d) {
        return d.length == 14 && !Digits.allSame(d)
            && Digits.mod11(d, 12, FIRST) == d[12]
            && Digits.mod11(d, 13, SECOND) == d[13];
    }

    @Override
    public String mask(CharSequence value) {
        return "**.***.***/****-" + orStars(Digits.last(Digits.of(value), 2));
    }
}
