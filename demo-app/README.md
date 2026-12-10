# demo-app

- Responsabilidade: app Spring Boot 4 com vazamentos plantados, alvo dos testes do LeakTrace.
- Dono: C
- API pública: nenhuma (não publicado). Endpoints abaixo.
- Depende de: leaktrace-annotations (módulo de montagem, isento da regra de dependência).

## Vazamentos plantados (dados sintéticos, ver `DemoData`)

| # | Sink | Endpoint | O que vaza |
|---|------|----------|------------|
| 1 | LOG | `POST /api/customers` | CPF no log de cadastro |
| 2 | HTTP_RESPONSE | `GET /api/me` | token interno de serviço no JSON |
| 3 | EXCEPTION | `POST /api/login` (senha errada) | senha digitada na mensagem da exception e no corpo do erro |
| 4 | HTTP_RESPONSE | `GET /api/diagnostics` | token no header `X-Internal-Token` |
| 5 | HTTP_RESPONSE | `GET /api/diagnostics` | token no corpo texto, escrito direto no writer do Servlet |

`PlantedLeaksTest` prova que todos acontecem sem o agente.

## Rodar

```bash
mvn -pl demo-app -am spring-boot:run
```

Com o agente (os vazamentos saem mascarados e são reportados no stderr):

```bash
./mvnw -q -pl demo-app,leaktrace-agent -am package -DskipTests
java -javaagent:leaktrace-agent/target/leaktrace-agent-0.1.0-SNAPSHOT.jar -jar demo-app/target/demo-app-0.1.0-SNAPSHOT.jar
```

Só reportar, sem alterar a saída: `-javaagent:...jar=alertOnly=true`.

No shutdown, o agente grava `leaktrace-report.json` no diretório atual (`-Dleaktrace.report.json=<caminho>` muda; `off` desliga). SARIF para CI: `-Dleaktrace.report.sarif=leaktrace.sarif`.

Tudo de uma vez (sobe, faz as requisições, encerra e grava o SARIF): `demo-app/scripts/run-with-agent.sh leaktrace.sarif`. É o que o workflow `leaktrace-demo.yml` usa com a Action.
