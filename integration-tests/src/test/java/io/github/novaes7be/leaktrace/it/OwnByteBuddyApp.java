package io.github.novaes7be.leaktrace.it;

import io.github.novaes7be.leaktrace.annotations.Sensitive;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.implementation.FixedValue;
import net.bytebuddy.matcher.ElementMatchers;

/**
 * Aplicação que usa o próprio ByteBuddy (versão diferente da do agente) e vaza um token numa
 * exceção. Roda numa JVM filha com {@code -javaagent}; imprime em stdout o que o teste confere.
 */
public final class OwnByteBuddyApp {

    /** Fonte sensível sintética. */
    record Credentials(@Sensitive(type = SensitiveType.TOKEN) String token) {
    }

    private OwnByteBuddyApp() {
    }

    public static void main(String[] args) throws Exception {
        Object generated = new ByteBuddy()
            .subclass(Object.class)
            .method(ElementMatchers.named("toString")).intercept(FixedValue.value("gerado pelo app"))
            .make()
            .load(OwnByteBuddyApp.class.getClassLoader())
            .getLoaded()
            .getDeclaredConstructor()
            .newInstance();
        System.out.println("bytebuddy-app=" + generated);
        System.out.println("bytebuddy-jar=" + ByteBuddy.class.getProtectionDomain().getCodeSource().getLocation());

        Credentials credentials = new Credentials(new String("tok-app-bb-0000"));
        IllegalStateException leak = new IllegalStateException("falha token=" + credentials.token());
        System.out.println("mensagem=" + leak.getMessage());
    }
}
