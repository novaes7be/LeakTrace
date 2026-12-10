# leaktrace-sinks

- Responsabilidade: detectar dado marcado chegando a log, resposta HTTP e exception.
- Dono: C
- API pública: implementações de `Sink` registradas via `ServiceLoader`.
- Depende de: leaktrace-core, leaktrace-annotations.

## Sinks

| id | Tipo | Alvo | BLOCK |
|----|------|------|-------|
| `log.slf4j` | LOG | `org.slf4j.Logger` trace..error | não loga |
| `exception.message` | EXCEPTION | construtores de `Throwable` com mensagem (só o argumento 0) | mensagem genérica |
| `http.jackson` | HTTP_RESPONSE | `JsonGenerator#writeString(String)`, Jackson 3 e 2 | valor genérico (a chamada não é pulada) |

Alvos referenciados só por nome: o módulo não depende de SLF4J nem de Jackson.
