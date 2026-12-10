package io.github.novaes7be.leaktrace.testapp;

/** Construtor interceptado nos testes, no papel de {@code Throwable(String)}. */
public class MessageHolder {

    private final String message;

    public MessageHolder(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
