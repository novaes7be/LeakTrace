# demo-app

- Responsabilidade: app Spring Boot 4 com vazamentos plantados, alvo dos testes do LeakTrace.
- Dono: C
- API pública: nenhuma (não publicado). Endpoints abaixo.
- Depende de: leaktrace-annotations e leaktrace-spring-boot-starter (módulo de montagem, isento da regra de dependência).

## Vazamentos plantados (dados sintéticos, ver `DemoData`)

| # | Sink | Endpoint | O que vaza |
|---|------|----------|------------|
| 1 | LOG | `POST /api/customers` | CPF no log de cadastro |
| 2 | HTTP_RESPONSE | `GET /api/me` | token interno de serviço no JSON |
| 3 | EXCEPTION | `POST /api/login` (senha errada) | senha digitada na mensagem da exception e no corpo do erro |
| 4 | HTTP_RESPONSE | `GET /api/diagnostics` | token no header `X-Internal-Token` |
| 5 | HTTP_RESPONSE | `GET /api/diagnostics` | token no corpo texto, escrito direto no writer do Servlet |
| 6 | LOG | `GET /api/customers/lookup?cpf=52998224725` | CPF de parâmetro sem `@Sensitive`; só a regra `br.cpf` acha |

`@Ignore`: no cadastro, `AuditTrail` registra o CPF completo num log de auditoria (`@Ignore(types = CPF)`); com o agente, essa linha sai intacta e sem evento. Não é vazamento plantado.

Controle sem dado sensível: `GET /api/products` (log + JSON), usado na medição de overhead ([docs/PERFORMANCE.md](../docs/PERFORMANCE.md)).

`PlantedLeaksTest` prova que todos acontecem sem o agente; `LeaksWithAgentIT` e `SpringStarterIT` (integration-tests) provam o efeito do agente.

## Passo a passo

### 1. Build

```bash
./mvnw -q -pl demo-app,leaktrace-agent -am package -DskipTests
```

### 2. Sem o agente

```bash
java -jar demo-app/target/demo-app-0.1.0-SNAPSHOT.jar
```

Em outro terminal:

```bash
curl -s -H 'Content-Type: application/json' -d '{"name":"Ana","cpf":"111.444.777-35"}' localhost:8080/api/customers
curl -s -H 'Content-Type: application/json' -d '{"username":"demo","password":"senha-errada-0000"}' localhost:8080/api/login
curl -s localhost:8080/api/me
curl -s -i localhost:8080/api/diagnostics
curl -s 'localhost:8080/api/customers/lookup?cpf=52998224725'
```

Tudo vaza:

```
log:          Cliente cadastrado: nome=Ana cpf=111.444.777-35
log:          Consulta de cliente: cpf=52998224725
/api/login:   "message":"Credenciais invalidas: usuario=demo senha=senha-errada-0000"
/api/me:      {"username":"demo","internalToken":"lt_demo_tok_0000000000000000"}
header:       X-Internal-Token: lt_demo_tok_0000000000000000
corpo:        status=ok token=lt_demo_tok_0000000000000000
```

### 3. Com o agente

Pare o demo (Ctrl+C) e suba de novo com `-javaagent`:

```bash
java -javaagent:leaktrace-agent/target/leaktrace-agent-0.1.0-SNAPSHOT.jar -jar demo-app/target/demo-app-0.1.0-SNAPSHOT.jar
```

Repita os `curl`. O valor real não sai mais:

```
log:          Cliente cadastrado: nome=Ana cpf=***.***.***-35
log:          Consulta de cliente: cpf=***.***.***-25
/api/login:   "message":"Credenciais invalidas: usuario=demo senha=[PASSWORD]"
/api/me:      {"username":"demo","internalToken":"[TOKEN]"}
header:       X-Internal-Token: [TOKEN]
corpo:        status=ok token=[TOKEN]
```

E cada achado aparece no stderr na hora (pacote `io.github.novaes7be.leaktrace.demo` abreviado):

```
[LeakTrace] HIGH CPF ***.***.***-35 em LOG log.slf4j demo.CustomerController#register(CustomerController.java:22) origem ANNOTATION demo.Customer#cpf
[LeakTrace] CRITICAL PASSWORD [PASSWORD] em EXCEPTION exception.message demo.LoginController#login(LoginController.java:32) origem ANNOTATION demo.LoginController$LoginRequest#password
[LeakTrace] CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.jackson ... origem ANNOTATION demo.ProfileController#internalToken
[LeakTrace] CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.header demo.DiagnosticsController#diagnostics(DiagnosticsController.java:24) ...
[LeakTrace] CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.servlet ...
[LeakTrace] HIGH CPF ***.***.***-25 em LOG log.slf4j demo.CustomerController#lookup(CustomerController.java:30) origem RULE br.cpf
```

No Ctrl+C, o resumo e o `leaktrace-report.json` no diretório atual:

```
[LeakTrace] Resumo: 6 achados
[LeakTrace]   CPF LOG: 2
[LeakTrace]   PASSWORD EXCEPTION: 1
[LeakTrace]   TOKEN HTTP_RESPONSE: 3
```

### 4. Variações

| Quero | Como |
|-------|------|
| só reportar, sem alterar a saída | `-javaagent:...jar=alertOnly=true` ou `--leaktrace.alert-only=true` (starter) |
| ignorar um local conhecido | `--leaktrace.allowlist[0].location-pattern=*.CustomerController#register --leaktrace.allowlist[0].reason=...` |
| SARIF para CI | `-Dleaktrace.report.sarif=leaktrace.sarif` |
| sem JSON | `-Dleaktrace.report.json=off` |
| ver o que foi instrumentado | `-Dleaktrace.debug=true` |

Opções `-D` vão antes de `-jar`; opções `--leaktrace.*` depois do jar.

## Tudo de uma vez

`demo-app/scripts/run-with-agent.sh leaktrace.sarif` sobe com o agente, faz as requisições, encerra e grava o SARIF. É o que o workflow `leaktrace-demo.yml` usa com a Action.

## Sem empacotar

Instale os módulos no repositório local uma vez (o prefixo `spring-boot` não resolve com `-am` nos outros módulos):

```bash
./mvnw -q -pl demo-app,leaktrace-agent -am install -DskipTests
./mvnw -pl demo-app spring-boot:run
./mvnw -pl demo-app spring-boot:run -Dspring-boot.run.jvmArguments="-javaagent:$PWD/leaktrace-agent/target/leaktrace-agent-0.1.0-SNAPSHOT.jar"
```
