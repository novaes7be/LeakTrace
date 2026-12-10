package io.github.novaes7be.leaktrace.testapp;

import io.github.novaes7be.leaktrace.annotations.Ignore;
import io.github.novaes7be.leaktrace.annotations.Sensitive;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;

@Ignore(types = SensitiveType.CPF, reason = "teste de @Ignore por tipo")
public class IgnoredService {

    public final int length;

    public IgnoredService(@Sensitive(type = SensitiveType.CPF) String cpf,
                          @Sensitive(type = SensitiveType.EMAIL) String email) {
        this.length = cpf.length() + email.length();
    }
}
