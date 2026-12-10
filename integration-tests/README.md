# integration-tests

- Responsabilidade: testes ponta a ponta do agente contra o demo-app.
- Dono: B
- API pública: nenhuma (não publicado).
- Depende de: módulo de montagem, isento da regra de dependência.

## Como funciona

- `DemoAppProcess` sobe o jar real do `demo-app` numa JVM filha (porta livre), com ou sem `-javaagent`, e guarda stdout (log da aplicação) e stderr (reporter do agente). `close()` envia SIGTERM para o resumo do shutdown ser impresso.
- Os jars vêm de `target/it-jars` (copiados pelo `maven-dependency-plugin`; as dependências existem só para ordenar o reactor e não entram no classpath).
- `LeaksWithAgentIT`: vazamentos #1 a #5 sem agente (acontecem), com agente (somem e geram eventos) e com `alertOnly=true` (passam e geram eventos). Com agente, o relatório JSON da JVM filha também é lido e conferido.

```bash
./mvnw -pl integration-tests -am verify
```
