package io.github.novaes7be.leaktrace.demo;

import java.math.BigDecimal;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Controle sem dado sensível: mesmo caminho (log + JSON) dos vazamentos, para medir overhead. */
@RestController
class ProductController {

    private static final Logger log = LoggerFactory.getLogger(ProductController.class);

    record Product(long id, String name, BigDecimal price) {
    }

    private static final List<Product> CATALOG = List.of(
        new Product(1, "Caderno", new BigDecimal("12.90")),
        new Product(2, "Caneta azul", new BigDecimal("3.50")),
        new Product(3, "Mochila", new BigDecimal("149.00")));

    @GetMapping("/api/products")
    List<Product> products() {
        log.info("Listando {} produtos", CATALOG.size());
        return CATALOG;
    }
}
