# LeakTrace

Java agent de taint tracking em runtime. Detecta dados sensíveis (CPF, cartão, token, senha) chegando a logs, respostas HTTP e mensagens de exceção, troca o valor pela versão mascarada antes de ele sair e reporta no terminal, em JSON e em SARIF.

```
[LeakTrace] HIGH CPF ***.***.***-35 em LOG log.slf4j com.acme.CustomerController#register(CustomerController.java:22) origem ANNOTATION com.acme.Customer#cpf
[LeakTrace] CRITICAL TOKEN [TOKEN] em HTTP_RESPONSE http.header com.acme.DiagnosticsController#diagnostics(DiagnosticsController.java:24) origem ANNOTATION com.acme.ProfileController#internalToken
```

> Status: 0.1.0-SNAPSHOT, ainda não publicado no Maven Central. Para usar as dependências abaixo em outro projeto, instale localmente: `./mvnw -q install -DskipTests`.

Requer Java 17+ (testado em 17, 21 e 25). Sem dependências na aplicação além das anotações.

## Quickstart

### 1. Marque as fontes

```xml
<dependency>
    <groupId>io.github.novaes7be</groupId>
    <artifactId>leaktrace-annotations</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

```java
public record Customer(String name, @Sensitive(type = SensitiveType.CPF) String cpf) { }

record LoginRequest(String username, @Sensitive(type = SensitiveType.PASSWORD) String password) { }

ProfileController(@Value("${internal.token}") @Sensitive(type = SensitiveType.TOKEN) String token) { }
```

`@Sensitive` vale em parâmetros, componentes de record e retornos de método (texto: `String`, `CharSequence`, `char[]`, `byte[]`). Ação por fonte: `@Sensitive(type = ..., action = Action.BLOCK)`. `@Ignore(reason = "...")` no parâmetro, método ou classe impede a marcação. No método (ou classe) que chama o log ou escreve a resposta, a chamada segue sem alteração e sem evento para os tipos listados, por exemplo numa trilha de auditoria que precisa do valor completo ([ADR-006](docs/adr/ADR-006-ignore-no-call-site.md)).

Validação no build (opcional): `leaktrace-processor` dá erro em `@Sensitive` sobre tipo que não é texto e avisa sobre `@Sensitive` + `@Ignore`, campo que não é rastreado e `toString()` que expõe o campo ([leaktrace-processor/README.md](leaktrace-processor/README.md)).

O valor anotado é achado no sink mesmo depois de concatenado, formatado ou serializado. Sem anotação, as regras ainda acham CPF, CNPJ e cartão no texto que chega aos sinks (dígitos verificadores e Luhn obrigatórios), com origem `RULE br.cpf`.

### 2a. Qualquer aplicação Java

```bash
./mvnw -q -pl leaktrace-agent -am package -DskipTests
java -javaagent:leaktrace-agent/target/leaktrace-agent-0.1.0-SNAPSHOT.jar -jar app.jar
```

### 2b. Spring Boot 4 (starter)

```xml
<dependency>
    <groupId>io.github.novaes7be</groupId>
    <artifactId>leaktrace-spring-boot-starter</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

O starter lê `leaktrace.*` do `application.properties` e entrega ao agente; o `-javaagent` continua necessário (para `spring-boot:run`, Docker e testes, ver [leaktrace-spring-boot-starter](leaktrace-spring-boot-starter/README.md)).

```properties
leaktrace.alert-only=true
leaktrace.minimum-severity=MEDIUM
leaktrace.allowlist[0].location-pattern=com.acme.audit.*
leaktrace.allowlist[0].reason=trilha de auditoria exige o documento
```

### 3. Veja o antes e depois

O [demo-app](demo-app/README.md) tem seis vazamentos plantados e o passo a passo.

## O que é coberto

| Sink | id | Alvo |
|------|----|------|
| LOG | `log.slf4j` | `org.slf4j.Logger` (trace a error); Logback e Log4j2 via SLF4J |
| EXCEPTION | `exception.message` | mensagem passada ao construtor de qualquer `Throwable` |
| HTTP_RESPONSE | `http.jackson` | strings serializadas pelo Jackson 2 e 3 |
| HTTP_RESPONSE | `http.servlet` | corpo escrito em `ServletOutputStream` e no writer do Tomcat |
| HTTP_RESPONSE | `http.header` | `HttpServletResponse#setHeader/addHeader` |

Regras (detectam sem anotação e definem a máscara do tipo; ajustáveis em `leaktrace.rules[n]`):

| Regra | Tipo | Detecta | Máscara |
|-------|------|---------|---------|
| `br.cpf` | CPF | 11 dígitos, com ou sem pontuação, dígitos verificadores válidos | `***.***.***-35` (2 últimos) |
| `br.cnpj` | CNPJ | 14 dígitos, com ou sem pontuação, dígitos verificadores válidos | `**.***.***/****-95` (2 últimos) |
| `card.pan` | CREDIT_CARD | 13 a 19 dígitos, Luhn, começa com 2 a 6 | `**** 1111` (4 últimos) |

Achado por regra usa a ação `MASK`, salvo `leaktrace.rules[n].action`. Trecho já achado por taint não gera achado duplicado.
| sem regra | `TOKEN`, `PASSWORD`, `API_KEY`... | só por `@Sensitive` | `[TOKEN]`, `[PASSWORD]` |

## Ações

| Ação | O que acontece no sink |
|------|------------------------|
| `MASK` (padrão) | o valor sai mascarado; o resto da mensagem segue igual |
| `BLOCK` | a chamada não acontece (log não é escrito, header não é gravado) ou o valor vira um marcador genérico |
| `ALERT` | o valor passa intacto; só reporta |

Precedência: `alert-only` > ação da regra (`leaktrace.rules[n].action`) > `@Sensitive(action)`.

## Configuração

| Onde | Opções |
|------|--------|
| Argumentos do agente: `-javaagent:leaktrace-agent.jar=alertOnly=true,minSeverity=MEDIUM` | `alertOnly`, `minSeverity` (`LOW`..`CRITICAL`), `config=<caminho>` |
| Arquivo YAML: `config=<caminho>` ou `leaktrace.yml` no diretório de trabalho | mesmas chaves do Spring, abaixo (raiz `leaktrace:` opcional) |
| Propriedades de sistema | `-Dleaktrace.report.json=<caminho>\|off`, `-Dleaktrace.report.sarif=<caminho>`, `-Dleaktrace.debug=true` |
| Spring (`leaktrace.*`, com o starter) | `alert-only`, `minimum-severity`, `rules[n].id/enabled/severity/action`, `allowlist[n].rule-id/location-pattern/reason`, `enabled` |

```yaml
leaktrace:
  alert-only: false
  minimum-severity: MEDIUM
  rules:
    - id: br.cpf
      severity: CRITICAL
      action: BLOCK
  allowlist:
    - location-pattern: com.acme.audit.*
      reason: logger de auditoria já mascara
```

Precedência: argumento explícito do agente > propriedades do Spring (com o starter, substituem o arquivo) > arquivo YAML > padrões ([ADR-005](docs/adr/ADR-005-reconfiguracao-pelo-starter.md)). Argumento inválido desativa o agente com um aviso; arquivo ausente (quando indicado), inválido ou com chave desconhecida gera aviso e o agente segue com os padrões.

## Saídas

| Saída | Quando | Padrão |
|-------|--------|--------|
| Terminal (stderr) | uma linha por achado, resumo no shutdown | sempre |
| JSON | no shutdown | `leaktrace-report.json` no diretório atual |
| SARIF 2.1.0 | no shutdown | desligado; `-Dleaktrace.report.sarif=leaktrace.sarif` |

Relatórios só contêm valores mascarados. O SARIF vai para o GitHub Code Scanning pela [GitHub Action](leaktrace-action/README.md), que também comenta um resumo no PR e pode falhar o job (`fail-on: HIGH`).

## Limitações conhecidas

- Regras só para CPF, CNPJ e cartão; token, senha e chave de API precisam de `@Sensitive`.
- Falso positivo de regra (número que passa no dígito verificador por acaso): use `leaktrace.allowlist` ou `rules[n].action=ALERT`.
- Campos de classe comum com `@Sensitive` não são marcados; use parâmetro, record ou getter.
- Logs fora do SLF4J (`System.out`, `java.util.logging` direto) não são inspecionados.
- Corpo HTTP: writers de Jetty e Undertow fora; bytes lidos como ISO-8859-1 (valor marcado com acento não é achado); valor dividido entre duas escritas não é achado.
- Achado no corpo escrito pelo writer aponta para o wrapper do Spring, e o do Jackson para o serializer; a Action reaponta para a origem no repositório.
- Valores com a mesma instância de `String` vindos de duas fontes mostram a primeira origem.
- Eventos antes do contexto Spring subir usam a configuração dos argumentos e do arquivo YAML.
- Java 24+: a JVM avisa sobre `sun.misc.Unsafe` usado pelo ByteBuddy embutido; é só um aviso.
- Overhead: ~0,3 µs por chamada de log curta, ~6 µs por KB de texto; p50 do demo praticamente igual ([docs/PERFORMANCE.md](docs/PERFORMANCE.md)).

## Build

```bash
./mvnw -q clean verify
```

Módulos, donos e regras: [docs/GUIA.md](docs/GUIA.md). Arquitetura: [docs/ARQUITETURA.md](docs/ARQUITETURA.md). Onde fica cada coisa: [docs/MAPA.md](docs/MAPA.md).

## Licença

[Apache License 2.0](LICENSE)
