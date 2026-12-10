package io.github.novaes7be.leaktrace.core.taint;

import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import java.util.List;
import org.junit.jupiter.api.Test;

class TaintedSpanTest {

    private static final TaintInfo INFO = new TaintInfo(SensitiveType.PASSWORD, Action.MASK,
        new Origin(Origin.Kind.ANNOTATION, "demo.Login#password", CodeLocation.UNKNOWN), List.of());

    @Test
    void rejectsInvalidRangeAndMissingInfo() {
        assertThrows(IllegalArgumentException.class, () -> new TaintedSpan(3, 3, INFO));
        assertThrows(IllegalArgumentException.class, () -> new TaintedSpan(-1, 2, INFO));
        assertThrows(NullPointerException.class, () -> new TaintedSpan(0, 2, null));
    }
}
