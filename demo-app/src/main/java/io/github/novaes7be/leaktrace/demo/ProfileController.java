package io.github.novaes7be.leaktrace.demo;

import io.github.novaes7be.leaktrace.annotations.Sensitive;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ProfileController {

    record Profile(String username, String internalToken) {
    }

    private final String internalToken;

    /**
     * O token vem da configuração ({@code demo.internal-token}), não de constante: constantes são
     * strings internadas, que o agente não marca (ADR-001).
     */
    ProfileController(@Value("${demo.internal-token}") @Sensitive(type = SensitiveType.TOKEN) String internalToken) {
        this.internalToken = internalToken;
    }

    @GetMapping("/api/me")
    Profile me() {
        // VAZAMENTO PLANTADO #2 (HTTP_RESPONSE): token interno de serviço devolvido ao cliente.
        return new Profile(DemoData.USERNAME, internalToken);
    }
}
