package io.github.novaes7be.leaktrace.sinks;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.rule.Rule;
import java.util.List;

/** Máscaras: escolhe a máscara de um valor e substitui trechos de um texto. */
public final class Masker {

    private Masker() {
    }

    /**
     * Máscara de um valor do tipo dado: a da primeira regra ativa do mesmo tipo, se o valor for
     * texto; senão um marcador genérico {@code [TIPO]}, que não revela nada do valor.
     */
    public static String mask(SensitiveType type, Object value, List<Rule> rules) {
        if (value instanceof CharSequence text) {
            for (Rule rule : rules) {
                if (rule.type() == type) {
                    return rule.mask(text);
                }
            }
        }
        return "[" + type + "]";
    }

    /** Trecho de texto a trocar por {@code replacement}. */
    public record Edit(int start, int end, String replacement) {
    }

    /**
     * {@code text} com cada trecho trocado. As edições devem estar em ordem e sem sobreposição
     * (como {@code findIn} e {@code Rule#find} entregam).
     */
    public static String apply(CharSequence text, List<Edit> edits) {
        StringBuilder out = new StringBuilder(text.length());
        int at = 0;
        for (Edit edit : edits) {
            out.append(text, at, edit.start()).append(edit.replacement());
            at = edit.end();
        }
        return out.append(text, at, text.length()).toString();
    }
}
