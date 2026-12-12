package io.github.novaes7be.leaktrace.demo;

import io.github.novaes7be.leaktrace.annotations.Ignore;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Trilha de auditoria que, por exigência (fictícia) de compliance, registra o documento completo em
 * um log protegido. O {@code @Ignore} declara a exceção no código: com o agente, a linha sai intacta
 * e sem evento. Não é vazamento plantado; é o caso de uso do {@code @Ignore}.
 */
@Component
class AuditTrail {

    private static final Logger log = LoggerFactory.getLogger("audit");

    @Ignore(types = SensitiveType.CPF, reason = "trilha de auditoria exige o documento completo")
    void customerRegistered(Customer customer) {
        log.info("Auditoria: cadastro cpf={}", customer.cpf());
    }
}
