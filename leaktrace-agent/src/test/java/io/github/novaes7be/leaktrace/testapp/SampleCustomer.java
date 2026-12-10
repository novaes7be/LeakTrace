package io.github.novaes7be.leaktrace.testapp;

import io.github.novaes7be.leaktrace.annotations.Sensitive;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;

public record SampleCustomer(String name, @Sensitive(type = SensitiveType.CPF) String cpf) {
}
