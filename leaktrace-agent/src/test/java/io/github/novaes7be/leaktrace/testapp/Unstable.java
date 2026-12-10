package io.github.novaes7be.leaktrace.testapp;

/** Alvo de um sink que falha: a chamada deve seguir normalmente. */
public class Unstable {

    public String echo(String value) {
        return value;
    }
}
