package io.github.novaes7be.leaktrace.testapp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Logger de teste: guarda os argumentos que realmente chegaram ao método. */
public class RecordingLogger implements TestLogger {

    private final List<List<Object>> calls = new ArrayList<>();

    @Override
    public void info(String format, Object argument) {
        calls.add(Arrays.asList(format, argument));
    }

    @Override
    public void info(String format, Object... arguments) {
        calls.add(Arrays.asList(format, arguments));
    }

    public List<List<Object>> calls() {
        return calls;
    }
}
