# leaktrace-taint-engine

- Responsabilidade: marcar objetos, propagar taint e responder consultas por identidade (ADR-001).
- Dono: A
- API pública: implementação de `TaintLookup`; pacote `io.github.novaes7be.leaktrace.engine`.
- Depende de: leaktrace-core, leaktrace-annotations.

## Limites e escolhas

- Marca por identidade (`WeakIdentityMap`, chaves fracas): o motor não impede o GC de coletar valores da aplicação.
- Busca por conteúdo (`findIn`, ADR-004): só os 4096 valores textuais marcados mais recentes, com 4+ caracteres, em textos de até 64 KB.
- Não marca `Number`, `Boolean`, `Character`, `Enum` nem `Class` (a JVM compartilha essas instâncias).
- Strings internadas (constantes) não são detectadas: `String.intern()` alteraria o pool da JVM. Se uma constante for passada a um parâmetro `@Sensitive`, ela fica marcada para todos os usos; por isso segredos devem vir de configuração.
