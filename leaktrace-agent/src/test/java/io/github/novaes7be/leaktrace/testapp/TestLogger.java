package io.github.novaes7be.leaktrace.testapp;

/** Interface interceptada nos testes, no papel de {@code org.slf4j.Logger}. */
public interface TestLogger {

    void info(String format, Object argument);

    void info(String format, Object... arguments);
}
