package io.github.novaes7be.leaktrace.rules;

import io.github.novaes7be.leaktrace.core.rule.Match;
import io.github.novaes7be.leaktrace.core.rule.Rule;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Base das regras de padrão numérico: um regex linear encontra candidatos e {@link #isValid}
 * confirma pelos dígitos. Os padrões não têm quantificadores aninhados ilimitados, então não há
 * backtracking catastrófico.
 */
abstract class PatternRule implements Rule {

    private final Pattern pattern;

    PatternRule(Pattern pattern) {
        this.pattern = pattern;
    }

    /** Confirma o candidato pelos dígitos (verificadores, Luhn, sequências repetidas). */
    abstract boolean isValid(int[] digits);

    @Override
    public List<Match> find(CharSequence text) {
        if (text == null || text.length() == 0) {
            return List.of();
        }
        List<Match> found = new ArrayList<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            if (isValid(Digits.of(text.subSequence(matcher.start(), matcher.end())))) {
                found.add(new Match(matcher.start(), matcher.end()));
            }
        }
        return List.copyOf(found);
    }

    /** Os dígitos finais ou {@code **} se não houver dígitos suficientes. */
    static String orStars(String lastDigits) {
        return lastDigits.isEmpty() ? "**" : lastDigits;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "[" + id() + "]";
    }
}
