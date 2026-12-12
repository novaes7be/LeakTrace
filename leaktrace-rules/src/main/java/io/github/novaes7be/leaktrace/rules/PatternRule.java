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
    private final int minDigits;

    /**
     * @param minDigits mínimo de dígitos de um candidato. Todo candidato é feito só de dígitos e
     *                  separadores ({@code . - /} e espaço), então cabe numa sequência contínua
     *                  desses caracteres: a regex só roda nas sequências com dígitos suficientes. O
     *                  resto do texto custa ~1 ns por caractere.
     */
    PatternRule(Pattern pattern, int minDigits) {
        this.pattern = pattern;
        this.minDigits = minDigits;
    }

    /** Confirma o candidato pelos dígitos (verificadores, Luhn, sequências repetidas). */
    abstract boolean isValid(int[] digits);

    @Override
    public List<Match> find(CharSequence text) {
        if (text == null) {
            return List.of();
        }
        List<Match> found = null;
        Matcher matcher = null;
        int length = text.length();
        int at = 0;
        while (at < length) {
            while (at < length && !isCandidateChar(text.charAt(at))) {
                at++;
            }
            int start = at;
            int digits = 0;
            while (at < length && isCandidateChar(text.charAt(at))) {
                if (isDigit(text.charAt(at))) {
                    digits++;
                }
                at++;
            }
            if (digits < minDigits) {
                continue;
            }
            if (matcher == null) {
                matcher = pattern.matcher(text).useTransparentBounds(true).useAnchoringBounds(false);
            }
            matcher.region(start, at);
            while (matcher.find()) {
                if (isValid(Digits.of(text.subSequence(matcher.start(), matcher.end())))) {
                    if (found == null) {
                        found = new ArrayList<>();
                    }
                    found.add(new Match(matcher.start(), matcher.end()));
                }
            }
        }
        return found == null ? List.of() : List.copyOf(found);
    }

    /** Mesma busca sem o atalho por sequências: referência para os testes de equivalência. */
    List<Match> findWholeText(CharSequence text) {
        List<Match> found = new ArrayList<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            if (isValid(Digits.of(text.subSequence(matcher.start(), matcher.end())))) {
                found.add(new Match(matcher.start(), matcher.end()));
            }
        }
        return found;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isCandidateChar(char c) {
        return isDigit(c) || c == '.' || c == '-' || c == '/' || c == ' ';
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
