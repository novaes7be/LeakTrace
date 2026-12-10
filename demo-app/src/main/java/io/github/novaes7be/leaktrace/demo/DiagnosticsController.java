package io.github.novaes7be.leaktrace.demo;

import io.github.novaes7be.leaktrace.annotations.Sensitive;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DiagnosticsController {

    private final String internalToken;

    DiagnosticsController(
        @Value("${demo.internal-token}") @Sensitive(type = SensitiveType.TOKEN) String internalToken) {
        this.internalToken = internalToken;
    }

    @GetMapping("/api/diagnostics")
    void diagnostics(HttpServletResponse response) throws IOException {
        // VAZAMENTO PLANTADO #4 (HTTP_RESPONSE, header): token num header de depuração.
        response.setHeader("X-Internal-Token", internalToken);
        response.setContentType("text/plain");
        // VAZAMENTO PLANTADO #5 (HTTP_RESPONSE, corpo): token escrito direto no writer do Servlet.
        response.getWriter().write("status=ok token=" + internalToken + "\n");
    }
}
