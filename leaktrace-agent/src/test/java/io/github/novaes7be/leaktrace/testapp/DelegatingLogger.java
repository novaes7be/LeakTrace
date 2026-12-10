package io.github.novaes7be.leaktrace.testapp;

/** Logger que delega para outro (como {@code ResponseFacade} → {@code Response}). */
public class DelegatingLogger implements TestLogger {

    private final TestLogger target;
    private final boolean failAfter;

    public DelegatingLogger(TestLogger target, boolean failAfter) {
        this.target = target;
        this.failAfter = failAfter;
    }

    @Override
    public void info(String format, Object argument) {
        target.info(format, argument);
        if (failAfter) {
            throw new IllegalStateException("falha da aplicação");
        }
    }

    @Override
    public void info(String format, Object... arguments) {
        target.info(format, arguments);
    }
}
