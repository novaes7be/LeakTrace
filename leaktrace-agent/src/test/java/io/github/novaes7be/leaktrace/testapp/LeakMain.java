package io.github.novaes7be.leaktrace.testapp;

import io.github.novaes7be.leaktrace.annotations.Sensitive;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;

/**
 * Executada numa JVM filha com o agente: senha marcada pelo construtor do record e concatenada
 * na mensagem de uma exceção. Saída: 0 = mensagem mascarada; 6 = mensagem com o valor original;
 * 7 = mensagem inesperada. Com {@code alert} como argumento, espera o valor original (alert-only).
 */
public final class LeakMain {

    record Login(String user, @Sensitive(type = SensitiveType.PASSWORD) String password) {
    }

    private LeakMain() {
    }

    public static void main(String[] args) {
        String typed = new String("senha-teste-0000");
        Login login = new Login("demo", typed);
        RuntimeException error = new IllegalStateException("falha: usuario=" + login.user()
            + " senha=" + login.password());
        boolean alert = args.length > 0 && args[0].equals("alert");
        String message = error.getMessage();
        if (message.contains(typed)) {
            System.exit(alert ? 0 : 6);
        }
        System.exit(message.equals("falha: usuario=demo senha=[PASSWORD]") && !alert ? 0 : 7);
    }
}
