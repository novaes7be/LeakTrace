# demo-app

- Responsabilidade: app Spring Boot 4 com três vazamentos plantados, alvo dos testes do LeakTrace.
- Dono: C
- API pública: nenhuma (não publicado). Endpoints abaixo.
- Depende de: leaktrace-annotations (módulo de montagem, isento da regra de dependência).

## Vazamentos plantados (dados sintéticos, ver `DemoData`)

| # | Sink | Endpoint | O que vaza |
|---|------|----------|------------|
| 1 | LOG | `POST /api/customers` | CPF no log de cadastro |
| 2 | HTTP_RESPONSE | `GET /api/me` | token interno de serviço no JSON |
| 3 | EXCEPTION | `POST /api/login` (senha errada) | senha digitada na mensagem da exception e no corpo do erro |

`PlantedLeaksTest` prova que os três acontecem sem o agente.

## Rodar

```bash
mvn -pl demo-app -am spring-boot:run
```

Com o agente (vazamentos #1 e #3 saem mascarados e são reportados no stderr):

```bash
./mvnw -q -pl demo-app,leaktrace-agent -am package -DskipTests
java -javaagent:leaktrace-agent/target/leaktrace-agent-0.1.0-SNAPSHOT.jar -jar demo-app/target/demo-app-0.1.0-SNAPSHOT.jar
```

Só reportar, sem alterar a saída: `-javaagent:...jar=alertOnly=true`. O vazamento #2 (HTTP) depende do sink HTTP (C4.1).
