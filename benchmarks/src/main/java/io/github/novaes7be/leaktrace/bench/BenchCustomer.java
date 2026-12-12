package io.github.novaes7be.leaktrace.bench;

import io.github.novaes7be.leaktrace.annotations.Sensitive;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;

/** Fonte anotada: com o agente, cada construção marca o CPF no motor. */
public record BenchCustomer(String name, @Sensitive(type = SensitiveType.CPF) String cpf) {
}
