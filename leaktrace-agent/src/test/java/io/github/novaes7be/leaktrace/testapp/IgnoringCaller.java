package io.github.novaes7be.leaktrace.testapp;

import io.github.novaes7be.leaktrace.annotations.Ignore;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;

/** Chamadas a sinks feitas de código com {@code @Ignore}: não geram evento nem alteram o valor. */
public final class IgnoringCaller {

    private IgnoringCaller() {
    }

    @Ignore(reason = "auditoria já mascara")
    public static void audit(TestLogger logger, String format, Object argument) {
        logger.info(format, argument);
    }

    @Ignore(types = SensitiveType.CPF, reason = "só CPF é esperado aqui")
    public static void cpfOnly(TestLogger logger, String format, Object first, Object second) {
        logger.info(format, first, second);
    }

    @Ignore(reason = "auditoria já mascara")
    public static void viaLambda(TestLogger logger, String format, Object argument) {
        Runnable call = () -> logger.info(format, argument);
        call.run();
    }

    /** Classe inteira suprimida, inclusive as aninhadas. */
    @Ignore(types = SensitiveType.TOKEN, reason = "cliente de integração legado")
    public static final class Audit {

        private Audit() {
        }

        public static void call(TestLogger logger, String format, Object argument) {
            Nested.call(logger, format, argument);
        }

        static final class Nested {

            private Nested() {
            }

            static void call(TestLogger logger, String format, Object argument) {
                logger.info(format, argument);
            }
        }
    }
}
