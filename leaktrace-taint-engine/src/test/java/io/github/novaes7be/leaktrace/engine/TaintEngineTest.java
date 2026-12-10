package io.github.novaes7be.leaktrace.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.PropagationStep;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.taint.TaintedSpan;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.util.List;
import org.junit.jupiter.api.Test;

class TaintEngineTest {

    private static final TaintInfo CPF = TestData.taintInfo(SensitiveType.CPF, Action.MASK);
    private static final TaintInfo PASSWORD = TestData.taintInfo(SensitiveType.PASSWORD, Action.BLOCK);

    private final TaintEngine engine = new TaintEngine();

    @Test
    void marksByIdentity() {
        String value = new String("111.444.777-35");
        assertFalse(engine.hasMarks());

        assertTrue(engine.mark(value, CPF));
        assertTrue(engine.hasMarks());

        assertEquals(CPF, engine.lookup(value).orElseThrow());
        assertTrue(engine.lookup(new String("111.444.777-35")).isEmpty());
        assertTrue(engine.lookup(null).isEmpty());
    }

    @Test
    void ignoresNullAndSharedJvmValues() {
        assertFalse(engine.mark(null, CPF));
        assertFalse(engine.mark(42, CPF));
        assertFalse(engine.mark(Boolean.TRUE, CPF));
        assertFalse(engine.mark('x', CPF));
        assertFalse(engine.mark(SensitiveType.CPF, CPF));
        assertFalse(engine.mark(String.class, CPF));
        assertFalse(engine.mark(new String("valor"), null));
        assertEquals(0, engine.size());
    }

    @Test
    void propagateAppendsStepAndKeepsOrigin() {
        String source = new String("senha-teste-0000");
        String derived = new String("x=senha-teste-0000");
        engine.mark(source, PASSWORD);
        PropagationStep step = new PropagationStep("String.concat", CodeLocation.UNKNOWN);

        assertTrue(engine.propagate(source, derived, step));

        TaintInfo info = engine.lookup(derived).orElseThrow();
        assertEquals(PASSWORD.origin(), info.origin());
        assertEquals(List.of(step), info.propagationPath());
        assertFalse(engine.propagate(new Object(), derived, step));
        assertFalse(engine.propagate(source, source, step));
    }

    @Test
    void findInLocatesTaintedValuesThatLostIdentity() {
        String password = new String("senha-teste-0000");
        engine.mark(password, PASSWORD);
        String message = "Credenciais invalidas: usuario=demo senha=" + password;

        List<TaintedSpan> spans = engine.findIn(message);

        assertEquals(1, spans.size());
        assertEquals(message.indexOf(password), spans.get(0).start());
        assertEquals(PASSWORD, spans.get(0).info());
    }

    @Test
    void findInSkipsShortValuesAndNullText() {
        engine.mark(new String("abc"), CPF);

        assertTrue(engine.findIn("contém abc no meio").isEmpty());
        assertTrue(engine.findIn(null).isEmpty());
        assertTrue(engine.hasNoContent());
    }

    @Test
    void findInRespectsCapacityAndTextLimit() {
        TaintEngine small = new TaintEngine(2, 20);
        String oldest = new String("valor-0001");
        String middle = new String("valor-0002");
        String newest = new String("valor-0003");
        small.mark(oldest, CPF);
        small.mark(middle, CPF);
        small.mark(newest, CPF);

        assertTrue(small.findIn(oldest.toString()).isEmpty());
        assertEquals(1, small.findIn(newest.toString()).size());
        assertTrue(small.lookup(oldest).isPresent());
        assertTrue(small.findIn("12345678901234567890" + newest).isEmpty());
    }

    @Test
    void remarkUpdatesContentInfo() {
        String value = new String("token-teste-0000");
        engine.mark(value, CPF);
        engine.mark(value, PASSWORD);

        assertEquals(PASSWORD, engine.findIn("x " + value).get(0).info());
    }

    @Test
    void overlappingSpansKeepEarlierThenLonger() {
        TaintedSpan shortSpan = new TaintedSpan(2, 6, CPF);
        TaintedSpan longSpan = new TaintedSpan(2, 10, CPF);
        TaintedSpan inside = new TaintedSpan(4, 8, CPF);
        TaintedSpan after = new TaintedSpan(10, 12, CPF);

        assertEquals(List.of(longSpan, after),
            ContentIndex.withoutOverlaps(List.of(inside, shortSpan, after, longSpan)));
        assertEquals(List.of(), ContentIndex.withoutOverlaps(List.of()));
    }

    @Test
    void toStringNeverShowsValues() {
        engine.mark(new String("111.444.777-35"), CPF);
        assertFalse(engine.toString().contains("111"));
    }
}
