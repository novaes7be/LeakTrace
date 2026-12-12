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
| `http.servlet` | HTTP_RESPONSE | `ServletOutputStream#write(byte[]…)`/`print(String)`, `CoyoteWriter#write` (Tomcat) | não escreve o trecho |
| `http.header` | HTTP_RESPONSE | `HttpServletResponse#setHeader/addHeader` (valor) | não grava o header |

Limites do `http.servlet`: bytes lidos como ISO-8859-1 (valor marcado não ASCII não é achado); valor dividido entre duas escritas não é achado; writers de Jetty/Undertow fora.

Todo sink procura, no texto: o valor marcado por identidade, valores marcados por conteúdo e, como segunda linha, as regras ativas (achado com origem `RULE`, ação padrão `MASK`). Trecho achado por taint não é contado de novo pela regra.

No agente, uma chamada aninhada ao mesmo sink na mesma thread (delegação entre camadas) não é inspecionada de novo.

Alvos referenciados só por nome: o módulo não depende de SLF4J nem de Jackson.
