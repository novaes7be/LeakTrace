package io.github.novaes7be.leaktrace.testapp;

/** Código "da aplicação" que chama o logger; deve aparecer como call site do evento. */
public final class LoggingCaller {

    private LoggingCaller() {
    }

    public static void call(TestLogger logger, String format, Object argument) {
        logger.info(format, argument);
    }
}
