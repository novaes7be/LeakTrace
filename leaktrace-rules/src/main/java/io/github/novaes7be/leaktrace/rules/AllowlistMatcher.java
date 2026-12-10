package io.github.novaes7be.leaktrace.rules;

import io.github.novaes7be.leaktrace.core.config.AllowlistEntry;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Decide se um achado é exceção conhecida ({@code allowlist:} da configuração).
 *
 * <p>Casa o glob de cada {@link AllowlistEntry} contra {@code classe#metodo} do call site
 * ({@code *} = qualquer sequência, {@code ?} = um caractere) e, se a entrada tiver
 * {@code ruleId}, exige que o achado venha dessa regra. Imutável e thread-safe.
 */
public final class AllowlistMatcher {

    private final List<Compiled> entries;

    public AllowlistMatcher(List<AllowlistEntry> allowlist) {
        List<Compiled> compiled = new ArrayList<>();
        for (AllowlistEntry entry : allowlist) {
            compiled.add(new Compiled(entry.ruleId(), glob(entry.locationPattern())));
        }
        this.entries = List.copyOf(compiled);
    }

    /** {@code true} se o evento deve ser descartado. */
    public boolean isAllowed(TaintEvent event) {
        Optional<String> ruleId = event.origin().kind() == Origin.Kind.RULE
            ? Optional.of(event.origin().identifier())
            : Optional.empty();
        return isAllowed(ruleId, event.sink().callSite());
    }

    /**
     * {@code true} se um achado da regra {@code ruleId} (vazio para fonte anotada) em
     * {@code callSite} é exceção conhecida.
     */
    public boolean isAllowed(Optional<String> ruleId, CodeLocation callSite) {
        if (entries.isEmpty()) {
            return false;
        }
        String location = callSite.className() + "#" + callSite.methodName();
        for (Compiled entry : entries) {
            boolean ruleMatches = entry.ruleId.isEmpty() || entry.ruleId.equals(ruleId);
            if (ruleMatches && entry.location.matcher(location).matches()) {
                return true;
            }
        }
        return false;
    }

    static Pattern glob(String glob) {
        StringBuilder regex = new StringBuilder();
        StringBuilder literal = new StringBuilder();
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*' || c == '?') {
                if (literal.length() > 0) {
                    regex.append(Pattern.quote(literal.toString()));
                    literal.setLength(0);
                }
                regex.append(c == '*' ? ".*" : ".");
            } else {
                literal.append(c);
            }
        }
        if (literal.length() > 0) {
            regex.append(Pattern.quote(literal.toString()));
        }
        return Pattern.compile(regex.toString());
    }

    private record Compiled(Optional<String> ruleId, Pattern location) {
    }
}
