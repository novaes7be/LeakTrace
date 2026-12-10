package io.github.novaes7be.leaktrace.rules;

/** Utilitários de dígitos: extração, dígitos verificadores (módulo 11) e Luhn. */
public final class Digits {

    private Digits() {
    }

    /** Só os dígitos ASCII de {@code text}, em ordem. */
    public static int[] of(CharSequence text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (isDigit(text.charAt(i))) {
                count++;
            }
        }
        int[] digits = new int[count];
        int at = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isDigit(c)) {
                digits[at++] = c - '0';
            }
        }
        return digits;
    }

    public static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** {@code true} se todos os dígitos são iguais (ex.: 000.000.000-00). */
    public static boolean allSame(int[] digits) {
        for (int d : digits) {
            if (d != digits[0]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Dígito verificador módulo 11 sobre {@code digits[0..length)}, com os pesos dados (CPF e CNPJ):
     * resto menor que 2 vira 0, senão 11 - resto.
     */
    public static int mod11(int[] digits, int length, int[] weights) {
        int sum = 0;
        for (int i = 0; i < length; i++) {
            sum += digits[i] * weights[i];
        }
        int rest = sum % 11;
        return rest < 2 ? 0 : 11 - rest;
    }

    /** Algoritmo de Luhn sobre todos os dígitos. */
    public static boolean luhn(int[] digits) {
        int sum = 0;
        boolean twice = false;
        for (int i = digits.length - 1; i >= 0; i--) {
            int d = digits[i];
            if (twice) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            twice = !twice;
        }
        return sum % 10 == 0;
    }

    /** Os {@code n} últimos dígitos como texto; vazio se houver menos que {@code n}. */
    public static String last(int[] digits, int n) {
        if (digits.length < n) {
            return "";
        }
        StringBuilder out = new StringBuilder(n);
        for (int i = digits.length - n; i < digits.length; i++) {
            out.append(digits[i]);
        }
        return out.toString();
    }
}
