# leaktrace-rules

- Responsabilidade: detectores de dados sensíveis (CPF, cartão, token...) e allowlist.
- Dono: B
- API pública: implementações de `Rule` registradas via `ServiceLoader`.
- Depende de: leaktrace-core, leaktrace-annotations.

## Regras

| id | Tipo | Severidade | Detecta | Máscara |
|----|------|------------|---------|---------|
| `br.cpf` | CPF | HIGH | 11 dígitos, com ou sem pontuação, dígitos verificadores válidos, não todos iguais | `***.***.***-NN` |
| `br.cnpj` | CNPJ | HIGH | 14 dígitos, com ou sem pontuação, dígitos verificadores válidos, não todos iguais | `**.***.***/****-NN` |
| `card.pan` | CREDIT_CARD | HIGH | 13 a 19 dígitos (espaço ou hífen), Luhn, primeiro dígito 2 a 6 (ISO/IEC 7812) | `**** NNNN` |

Usadas pelos sinks como segunda linha de defesa: acham dados sem `@Sensitive`. O primeiro dígito do cartão descarta timestamps em milissegundos e IDs numéricos, que passam no Luhn 1 vez em 10.
