# Mapa do repositório

Onde fica cada coisa. Arquitetura e regras em [ARQUITETURA.md](ARQUITETURA.md).

## Módulos

Pacote base: `io.github.novaes7be.leaktrace.<pacote>`.

| Diretório | Pacote | Dono | Responsabilidade | Depende de | Tipos principais |
|-----------|--------|------|------------------|------------|------------------|
| `leaktrace-bom/` | — | A | versões alinhadas para consumidores | nada (sem parent) | — |
| `leaktrace-annotations/` | `annotations` | A | marcar fontes e supressões | nada | `@Sensitive`, `@Ignore`, `SensitiveType`, `Action` |
| `leaktrace-core/` | `core` | A | contratos, eventos, configuração, fakes | annotations | `TaintEvent`, `Sink`, `Rule`, `Reporter`, `TaintLookup`, `SinkPolicy`, `LeakTraceConfig` |
| `leaktrace-taint-engine/` | `engine` | A | mapa fraco por identidade e busca por conteúdo | core | `TaintEngine`, `WeakIdentityMap`, `ContentIndex` |
| `leaktrace-agent/` | `agent` | A | premain, leitura do `leaktrace.yml`, ByteBuddy, jar shaded, ponte no bootstrap | todos (montagem) | `LeakTraceAgent`, `AgentStarter`, `AgentArgs`, `YamlConfig`, `Installer`, `ConfigPolicy`, `EventPipeline`, `bridge.LeakTraceBridge` |
| `leaktrace-rules/` | `rules` | B | detectores e allowlist | core | `CpfRule`, `CnpjRule`, `CardRule`, `AllowlistMatcher` |
| `leaktrace-processor/` | `processor` | B | validação de anotações no build (erro de tipo, avisos de `@Ignore`, campo e `toString`) | nenhuma em runtime | `LeakTraceProcessor`, `ToStringCheck` |
| `leaktrace-sinks/` | `sinks` | C | LOG, HTTP_RESPONSE, EXCEPTION | core | `Slf4jLogSink`, `ThrowableMessageSink`, `JacksonStringSink`, `ServletBodySink`, `ServletHeaderSink`, `Masker` |
| `leaktrace-reporter/` | `reporter` | C | terminal, JSON, SARIF | core | `TerminalReporter`, `json.JsonReporter`, `sarif.SarifReporter` |
| `leaktrace-spring-boot-starter/` | `spring` | C | propriedades `leaktrace.*` entregues ao agente (ADR-005) | montagem | `LeakTraceAutoConfiguration`, `LeakTraceProperties` |
| `leaktrace-action/` | — | C | GitHub Action (SARIF + comentário no PR) | nenhum módulo Java | `action.yml`, `leaktrace_action.py` |
| `integration-tests/` | `it` | B | ponta a ponta com agente | montagem | `LeaksWithAgentIT`, `SpringStarterIT`, `DemoAppProcess` |
| `benchmarks/` | `bench` | A | JMH e carga no demo, com e sem agente (manual, não publicado) | montagem | `Main`, `SinkInspectBenchmark`, `AgentOverheadBenchmark`, `LoadTest` |
| `demo-app/` | `demo` | C | Spring Boot 4 com 6 vazamentos plantados | annotations, starter | `DemoData`, `PlantedLeaksTest`, `scripts/run-with-agent.sh` |

Cada módulo tem um `README.md` com responsabilidade, dono, API pública e dependências.

## Dentro do core

```
leaktrace-core/src/
├── main/java/io/github/novaes7be/leaktrace/core/
│   ├── event/    TaintEvent, Severity, CodeLocation, Origin, PropagationStep, SinkRef   [contrato]
│   ├── sink/     Sink, SinkType, InterceptionPoint, SinkInvocation, SinkOutcome, SinkPolicy [contrato]
│   ├── rule/     Rule, Match                                                           [contrato]
│   ├── report/   Reporter                                                              [contrato]
│   ├── taint/    TaintLookup, TaintInfo, TaintedSpan
│   └── config/   LeakTraceConfig, RuleConfig, AllowlistEntry
├── testFixtures/java/.../core/testing/   fakes, publicados com classifier test-fixtures
└── test/java/                            testes do core e dos fakes
```

Usar os fakes em outro módulo:

```xml
<dependency>
    <groupId>io.github.novaes7be</groupId>
    <artifactId>leaktrace-core</artifactId>
    <classifier>test-fixtures</classifier>
    <scope>test</scope>
</dependency>
```

## Arquivos de raiz e infraestrutura

| Caminho | O que é |
|---------|---------|
| `pom.xml` | parent: versões, plugins, enforcer, Checkstyle, JaCoCo |
| `mvnw`, `.mvn/` | Maven wrapper (Maven 3.10.0) |
| `config/checkstyle/` | regras de estilo e supressões |
| `.github/workflows/ci.yml` | build e testes em PR, Java 17, 21 e 25; testes da Action |
| `.github/workflows/release.yml` | publicação no Maven Central por tag `v*` ([RELEASE.md](RELEASE.md)) |
| `.github/workflows/leaktrace-demo.yml` | demo com o agente e a Action (SARIF no Code Scanning, comentário no PR) |
| `.github/CODEOWNERS` | donos por módulo |
| `.github/pull_request_template.md`, `.github/ISSUE_TEMPLATE/` | templates |
| `README.md` | uso: quickstart, configuração, saídas, limitações |
| `docs/GUIA.md` | mapa de módulos, donos, contratos e regras |
| `CONTRIBUTING.md`, `SECURITY.md`, `LICENSE` | contribuição, segurança, Apache-2.0 |

## Documentos

| Documento | Conteúdo |
|-----------|----------|
| [PLANO.md](PLANO.md) | objetivo, cronograma de 6 semanas, definição de pronto, riscos |
| [PERFORMANCE.md](PERFORMANCE.md) | overhead medido e como reproduzir |
| [RELEASE.md](RELEASE.md) | publicação no Maven Central: preparo único e passos por versão |
| [ARQUITETURA.md](ARQUITETURA.md) | camadas, contratos, ciclo de vida, empacotamento, testes |
| [BACKLOG.md](BACKLOG.md) | tarefas por dev, semanas 2 a 6, com critérios de aceite |
| [PLANO-DETALHADO.md](PLANO-DETALHADO.md) | escopo do M50 (~50%), decisões pendentes, mapa de classes e classloaders, fases, plano dos devs B e C |
| [BRANCH_PROTECTION.md](BRANCH_PROTECTION.md) | regras do `main` e comando para aplicar |
| [adr/](adr/README.md) | decisões de arquitetura |
