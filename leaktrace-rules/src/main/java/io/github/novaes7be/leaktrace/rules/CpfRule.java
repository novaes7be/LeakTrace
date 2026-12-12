package io.github.novaes7be.leaktrace.rules;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.util.regex.Pattern;

/** CPF com ou sem pontuação, validado pelos dígitos verificadores. Máscara: {@code ***.***.***-NN}. */
public final class CpfRule extends PatternRule {

    public static final String ID = "br.cpf";

    private static final Pattern CANDIDATE =
        Pattern.compile("(?<![0-9])[0-9]{3}\\.?[0-9]{3}\\.?[0-9]{3}-?[0-9]{2}(?![0-9])");
    private static final int[] FIRST = {10, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int[] SECOND = {11, 10, 9, 8, 7, 6, 5, 4, 3, 2};

    public CpfRule() {
        super(CANDIDATE, 11);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public SensitiveType type() {
        return SensitiveType.CPF;
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    boolean isValid(int[] d) {
        return d.length == 11 && !Digits.allSame(d)
            && Digits.mod11(d, 9, FIRST) == d[9]
            && Digits.mod11(d, 10, SECOND) == d[10];
    }

    @Override
    public String mask(CharSequence value) {
        return "***.***.***-" + orStars(Digits.last(Digits.of(value), 2));
    }
}
