# leaktrace-agent

- Responsabilidade: premain/agentmain, instrumentação ByteBuddy e jar shaded (ADR-002).
- Dono: A
- API pública: `-javaagent:leaktrace-agent.jar`; nenhuma API Java para usuários.
- Depende de: todos os módulos de implementação (módulo de montagem, isento da regra de dependência).

## Uso

```bash
java -javaagent:leaktrace-agent-<versão>.jar=alertOnly=false,minSeverity=LOW -jar app.jar
```

| Argumento | Valores | Padrão |
|-----------|---------|--------|
| `alertOnly` | `true`, `false` | `false` |
| `minSeverity` | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` | `LOW` |

Argumento inválido desativa o agente com um aviso no stderr; a aplicação segue normalmente.

## Dois jars

| Jar | Conteúdo | Classloader |
|-----|----------|-------------|
| `leaktrace-agent-<v>.jar` | `agent`, `rules`, `sinks`, `reporter`, ByteBuddy relocado (`io.github.novaes7be.leaktrace.shaded.bytebuddy`) e `leaktrace-bootstrap.jar` como recurso | sistema |
| `leaktrace-bootstrap.jar` (classifier `bootstrap`) | `annotations`, `core`, `engine`, `agent.bridge` | bootstrap, anexado no premain |

Os advices chamam só `agent.bridge.LeakTraceBridge`, visível para qualquer classloader, inclusive o das classes do JDK. Ver docs/PLANO-DETALHADO.md, seção 3.5.

## Testes

- Unitários (surefire): argumentos, política, pipeline, descoberta de componentes, ponte.
- `*IT` (failsafe): conteúdo dos dois jars e JVM filha com `-javaagent` (sobe, imprime o resumo no shutdown; argumento inválido não derruba a aplicação).
- Cobertura mínima reduzida (60% linhas, 50% branches): o premain e a injeção no bootstrap só rodam de verdade em outra JVM.
