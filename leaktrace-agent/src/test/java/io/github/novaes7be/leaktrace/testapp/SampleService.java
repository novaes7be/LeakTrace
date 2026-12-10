package io.github.novaes7be.leaktrace.testapp;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.Ignore;
import io.github.novaes7be.leaktrace.annotations.Sensitive;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;

public class SampleService {

    private final String token;

    public SampleService(@Sensitive(type = SensitiveType.TOKEN, action = Action.BLOCK) String token) {
        this.token = token;
    }

    public String token() {
        return token;
    }

    public int login(String user, @Sensitive(type = SensitiveType.PASSWORD) char[] password) {
        return user.length() + password.length;
    }

    @Sensitive(type = SensitiveType.API_KEY)
    public String apiKey(String seed) {
        return "key-" + seed;
    }

    public int ignored(@Ignore(reason = "teste") @Sensitive(type = SensitiveType.CPF) String cpf) {
        return cpf.length();
    }

    public int notText(@Sensitive(type = SensitiveType.CPF) Object value) {
        return value.hashCode();
    }
}
