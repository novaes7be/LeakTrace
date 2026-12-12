package io.github.novaes7be.leaktrace.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customers")
class CustomerController {

    private static final Logger log = LoggerFactory.getLogger(CustomerController.class);

    private final AuditTrail audit;

    CustomerController(AuditTrail audit) {
        this.audit = audit;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    void register(@RequestBody Customer customer) {
        // VAZAMENTO PLANTADO #1 (LOG): CPF completo no log.
        log.info("Cliente cadastrado: nome={} cpf={}", customer.name(), customer.cpf());
        audit.customerRegistered(customer);
    }

    @GetMapping("/lookup")
    String lookup(@RequestParam String cpf) {
        // VAZAMENTO PLANTADO #6 (LOG): CPF de um parâmetro sem @Sensitive. Só a regra br.cpf acha.
        log.info("Consulta de cliente: cpf={}", cpf);
        return "nao encontrado";
    }
}
