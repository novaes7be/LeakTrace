# Plano detalhado até o marco M50 e plano para os devs B e C

Documento de execução. Complementa [PLANO.md](PLANO.md) (o quê e quando), [ARQUITETURA.md](ARQUITETURA.md) (como) e [BACKLOG.md](BACKLOG.md) (tarefas). Onde este documento muda o plano original, isso está marcado como **Mudança** e só vale depois de aprovado (seção 2).

Sumário:

1. [Escopo do M50](#1-escopo-do-m50)
2. [Decisões que precisam de aprovação antes de codar](#2-decisões-que-precisam-de-aprovação-antes-de-codar)
3. [Mapa da aplicação](#3-mapa-da-aplicação)
4. [Ordem de implementação até o M50](#4-ordem-de-implementação-até-o-m50)
5. [Testes e qualidade](#5-testes-e-qualidade)
6. [Riscos técnicos](#6-riscos-técnicos)
7. [Plano para os devs B e C após o M50](#7-plano-para-os-devs-b-e-c-após-o-m50)
8. [Checklist para não errar](#8-checklist-para-não-errar)

---

## 1. Escopo do M50

> **Status do M50 (2026-12-10): concluído.** Fases F0 a F8 no `main` (PRs #4 a #12). Vazamentos #1 e #3 mascarados e reportados com o agente real, provados em `LeaksWithAgentIT` no CI (Java 17 e 21). Itens parciais e pendentes estão anotados no BACKLOG; os devs B e C seguem a seção 7.
>
> Lições da implementação, para quem continuar:
> - Recursos de um jar anexado ao bootstrap não aparecem em `getResource`. O ByteBuddy precisa do bootstrap jar como localizador de fallback, senão descarta `@Sensitive` em silêncio (`Installer.locations`).
> - O shade não reloca caminhos em `META-INF/versions`; os arquivos multi-release do ByteBuddy (adaptador da ClassFile API, Java 24+) ficam fora do jar.
> - Advice em construtor não usa `suppress`: um tratador de exceção antes do `super()` não é verificável.
> - Teste de instrumentação na mesma JVM nunca instrumenta classes do JDK (a ponte não está no bootstrap). `Throwable` só é testado em JVM filha (`AgentJarIT`).
> - `-Dleaktrace.debug=true` lista as classes instrumentadas e os erros de instrumentação.

**M50** é o marco de ~50% do projeto: uma fatia vertical que funciona de ponta a ponta.

> Com `-javaagent:leaktrace-agent.jar`, o demo-app sobe normalmente; os vazamentos #1 (CPF no log) e #3 (senha na exceção) são detectados, o valor real é substituído pela versão mascarada antes de chegar ao log e ao corpo do erro, e cada achado aparece no terminal em tempo real e no resumo do shutdown. Um teste em `integration-tests` prova isso em Java 17 e 21.

### Contagem

O backlog das semanas 2 a 6 tem 34 tarefas. O M50 fecha 16 delas, mais a semana 1 já concluída:

| Fica pronto no M50 | Fica para depois |
|--------------------|------------------|
| A2.1, A2.2, A2.3, A3.1, A3.3, A4.1, A4.2 | A: A3.2 (propagação precisa, ver D1), A5.1, A5.2, A6.1, A6.2 |
| B2.1, B2.3, B2.4, B3.1, B4.1 | B: B2.2, B3.2, B4.2, B5.1, B5.2, B6.1, B6.2 |
| C2.1, C2.2, C3.1, C3.2 | C: C4.1, C4.2, C5.1, C5.2, C6.1, C6.2 |

As tarefas de B e C feitas no M50 são as do caminho crítico (sem elas não há fatia vertical). Os donos revisam o PR e assumem o código a partir daí (ver D3).

### Fora do M50, de propósito

- Vazamento #2 (HTTP): é a primeira tarefa do dev C depois do M50 (C4.1), com o sink LOG como modelo.
- YAML de configuração: no M50 o agente usava `LeakTraceConfig.defaults()` mais argumentos do agente. O leitor YAML entrou depois (A3.1, `YamlConfig`).
- Propagação instrumentada em `String`/`StringBuilder` (A3.2): substituída pela busca por conteúdo (D1) no M50.

---

## 2. Decisões que precisam de aprovação antes de codar

Pela regra do projeto, mudança em contrato do core exige aprovação dos três devs. D1 e D2 mudam contrato; D3 e D4 são de processo.

**Status (2026-12-10):** D1, D2, D3 e D4 aprovados pelo tech lead, todos na opção recomendada. A aprovação de D1 e D2 pelos três devs acontece na revisão do PR da fase F0 (ADR-004).

### D1. Busca de valores marcados por conteúdo (muda `TaintLookup`)

**Problema verificado.** `"senha=" + password` compila para `invokedynamic makeConcatWithConstants` (conferido com `javap` em `LoginController`). Essa concatenação não passa por `String.concat` nem por `StringBuilder`, então a propagação da semana 3 (A3.2) não veria o vazamento #3. O mesmo vale para qualquer `+` em código compilado com Java 9+.

**Proposta.** O motor, além da consulta por identidade, responde "quais valores marcados e ainda vivos aparecem literalmente neste texto?". O sink usa isso na mensagem final do log, na mensagem da exceção e no corpo HTTP.

```java
// core.taint (novo)
public record TaintedSpan(int start, int end, TaintInfo info) { }

// core.taint.TaintLookup (método novo)
/** Valores marcados e vivos contidos em text, em ordem e sem sobreposição. Nunca lança exceção. */
List<TaintedSpan> findIn(CharSequence text);
```

Consequências:

- Cobre `+`, `String.format`, `MessageFormat`, Jackson, qualquer serializador, sem instrumentar `String`.
- **Mudança**: A3.2 (instrumentar `String`/`StringBuilder`) sai do caminho crítico e vira melhoria opcional; o `propagationPath` fica vazio nos eventos do M50.
- Custo: proporcional a (número de valores marcados vivos) × (tamanho do texto). Limites: só valores com 4+ caracteres, no máximo 4096 valores vivos varridos (os mais recentes), texto truncado em 64 KB. Medido em A5.1.
- ADR-004 registra a decisão e complementa (não substitui) o ADR-001.

Alternativa descartada: instrumentar `StringConcatFactory`. As estratégias geram classes ocultas em runtime e mudam entre versões do JDK; é frágil.

### D2. Política acessível ao sink (muda `SinkInvocation`; resolve a pendência do B4.2)

**Problema.** Para montar o `SinkOutcome` o sink precisa saber a ação efetiva (com `alertOnly` e overrides de regra), a severidade efetiva e as regras ativas para varrer o texto. Hoje nenhum contrato dá isso ao sink.

**Proposta.**

```java
// core.sink (novo)
public interface SinkPolicy {
    /** Regras ativas, já filtradas pela configuração. */
    List<Rule> rules();
    /** alert-only > rules[].action > ação declarada (@Sensitive) > MASK. */
    Action action(Origin origin, Action declared);
    /** rules[].severity > Rule#defaultSeverity() > tabela por tipo (abaixo). */
    Severity severity(Origin origin, SensitiveType type);
}

// core.sink.SinkInvocation (método novo)
SinkPolicy policy();
```

Tabela de severidade para fontes anotadas (sem regra): CPF, CNPJ, CREDIT_CARD → HIGH; PASSWORD, TOKEN, API_KEY → CRITICAL; EMAIL, PHONE, OTHER → MEDIUM.

O agente implementa `SinkPolicy` a partir de `LeakTraceConfig`. Os fakes do core ganham `FakeSinkPolicy` no mesmo PR.

### D3. Quem implementa o M50

| Opção | Como | Prós | Contras |
|-------|------|------|---------|
| **a) Fatia vertical (recomendada)** | Implemento as 16 tarefas do M50, inclusive as de B e C no caminho crítico. B e C revisam os PRs dos seus módulos e assumem o código. | Chega ao M50 sem esperar ninguém; contratos testados de verdade antes de três pessoas construírem em cima. | B e C herdam código que não escreveram; precisam revisar com atenção. |
| b) Só os módulos do dev A | Implemento A2.x, A3.x, A4.x; B e C fazem as suas tarefas em paralelo. | Respeita a propriedade dos módulos. | O M50 depende do ritmo dos três; a integração só acontece no fim. |

### D4. Base dos branches

O PR [#1](https://github.com/novaes7be/LeakTrace/pull/1) (semana 1) está aberto e com CI verde. Recomendado: fazer o merge do #1 antes de começar, e cada fase da seção 4 vira um branch e um PR a partir do `main`. Alternativa: empilhar os branches em `chore/semana-1` (mais rebase depois).

### Mudanças de plano sem mudança de contrato (para registro)

- **demo-app**: o token interno sai de constante e passa a vir de configuração (`demo.internal-token`), injetado pelo construtor com `@Sensitive` no parâmetro. Motivo: constantes de compilação são internadas, e o ADR-001 proíbe marcar strings internadas. Também é mais realista (segredo vem de configuração). O vazamento #2 continua igual para quem chama a API.
- **Sink LOG**: no M50 cobre só SLF4J. `System.out`/`PrintStream` fica fora porque o próprio reporter escreve no terminal (risco de recursão).
- **Cobertura do agent**: meta de linhas 60% no módulo `leaktrace-agent`, justificada no pom: premain e instalação no bootstrap só rodam de verdade nos testes de integração, em outra JVM.

---

## 3. Mapa da aplicação

### 3.1 Módulos, dependências e artefatos

```
                         ┌──────────────────────────┐
                         │  leaktrace-annotations   │  @Sensitive, @Ignore, SensitiveType, Action
                         └────────────▲─────────────┘
                         ┌────────────┴─────────────┐
                         │      leaktrace-core      │  contratos + config + fakes (test-fixtures)
                         └─▲──────▲──────▲──────▲───┘
            ┌──────────────┘      │      │      └──────────────┐
 ┌──────────┴─────────┐ ┌─────────┴───┐ ┌┴───────────┐ ┌───────┴─────────┐
 │ leaktrace-taint-   │ │ leaktrace-  │ │ leaktrace- │ │ leaktrace-      │
 │ engine (A)         │ │ rules (B)   │ │ sinks (C)  │ │ reporter (C)    │
 └──────────▲─────────┘ └─────▲───────┘ └─────▲──────┘ └───────▲─────────┘
            └─────────────────┴───────┬───────┴────────────────┘
                              ┌───────┴────────┐
                              │ leaktrace-agent│ (A) montagem: depende de todos
                              └───────▲────────┘
                     ┌────────────────┴──────────────┐
             ┌───────┴──────────┐            ┌───────┴────────┐
             │ integration-tests│ (B)        │ demo-app (C)   │ só annotations
             └──────────────────┘            └────────────────┘
```

O `leaktrace-agent` produz **dois jars**:

| Artefato | Conteúdo | Carregado por |
|----------|----------|---------------|
| `leaktrace-agent-<v>.jar` (shaded, é o que o usuário passa em `-javaagent`) | `agent` (premain, instalação, advices), `rules`, `sinks`, `reporter`, ByteBuddy relocado; contém `leaktrace-bootstrap.jar` como recurso | classloader de sistema |
| `leaktrace-bootstrap.jar` (extraído para um arquivo temporário no premain) | `annotations`, `core`, `engine`, `agent.bridge` | bootstrap (`appendToBootstrapClassLoaderSearch`) |

Por que dois: o código inserido nos advices roda dentro de classes da aplicação e do JDK (Logback no classloader do Spring Boot, `Throwable` no bootstrap). Ele só chama `LeakTraceBridge`, que precisa estar visível para todos os classloaders, ou seja, no bootstrap. As classes do core ficam só no bootstrap (excluídas do jar shaded) para existir uma única cópia de `TaintEvent`, `Sink` etc. na JVM.

### 3.2 Mapa de classes (o que será criado até o M50)

Pacote base `io.github.novaes7be.leaktrace`. **Contrato** = implementa interface do core.

| Módulo | Classe | Papel | Contrato |
|--------|--------|-------|----------|
| core | `taint.TaintedSpan` | trecho de texto que contém valor marcado (D1) | novo |
| core | `sink.SinkPolicy` | ação, severidade e regras efetivas (D2) | novo |
| core (fixtures) | `testing.FakeSinkPolicy` | política programável para testes | — |
| engine | `engine.WeakIdentityMap<V>` | mapa fraco por identidade, segmentado, thread-safe | — |
| engine | `engine.TaintEngine` | `mark`, `lookup`, `findIn`, limites de D1 | `TaintLookup` |
| engine | `engine.ContentIndex` | lista dos valores vivos recentes para `findIn` | — |
| rules | `rules.CpfRule`, `rules.CnpjRule` | detecção com dígito verificador, máscara | `Rule` |
| rules | `rules.CardRule` | PAN com Luhn (antecipado de B2.2, usado no teste de 2ª linha) | `Rule` |
| rules | `rules.Digits` | utilitário de dígitos verificadores e Luhn | — |
| rules | `rules.AllowlistMatcher` | glob em `classe#metodo` + `ruleId` | — |
| rules | `META-INF/services/...core.rule.Rule` | registro via `ServiceLoader` | — |
| sinks | `sinks.SinkSupport` | varre argumentos (identidade), texto (`findIn` + regras), monta eventos e `SinkOutcome` | — |
| sinks | `sinks.Masker` | substitui trechos de um texto pela máscara | — |
| sinks | `sinks.Slf4jLogSink` | `org.slf4j.Logger` trace..error, com subtipos | `Sink` |
| sinks | `sinks.ThrowableMessageSink` | construtores de `java.lang.Throwable` com mensagem | `Sink` |
| sinks | `META-INF/services/...core.sink.Sink` | registro | — |
| reporter | `reporter.TerminalReporter` | linha por achado + resumo; fila limitada, thread daemon | `Reporter` |
| reporter | `reporter.EventFormatter` | formatação de uma linha e do resumo | — |
| reporter | `META-INF/services/...core.report.Reporter` | registro | — |
| agent | `agent.LeakTraceAgent` | `premain`/`agentmain`, isolamento total de falhas | — |
| agent | `agent.AgentArgs` | parse de `alertOnly=true,minSeverity=HIGH` | — |
| agent | `agent.BootstrapInjector` | extrai `leaktrace-bootstrap.jar` e injeta no bootstrap | — |
| agent | `agent.Components` | `ServiceLoader` de `Rule`, `Sink`, `Reporter` | — |
| agent | `agent.ConfigPolicy` | `SinkPolicy` a partir de `LeakTraceConfig` | `SinkPolicy` |
| agent | `agent.EventPipeline` | severidade mínima, allowlist, entrega aos reporters | — |
| agent | `agent.Installer` | `AgentBuilder` do ByteBuddy: fontes e sinks | — |
| agent | `agent.advice.SourceParameterAdvice` | marca parâmetros `@Sensitive` na entrada | — |
| agent | `agent.advice.SourceReturnAdvice` | marca o retorno de métodos `@Sensitive` | — |
| agent | `agent.advice.SinkAdvice` | chama a ponte e aplica `Replace`/`Block` | — |
| agent (bootstrap) | `agent.bridge.LeakTraceBridge` | métodos estáticos chamados pelos advices; trava de reentrância | — |
| agent (bootstrap) | `agent.bridge.BridgeInvocation` | `SinkInvocation` sem cópia de argumentos | `SinkInvocation` |
| agent (bootstrap) | `agent.bridge.CallSites` | `StackWalker` só quando há achado; pula frames de framework | — |
| integration-tests | `it.DemoAppProcess` | sobe o jar do demo com `-javaagent`, porta livre, captura saída | — |
| integration-tests | `it.LeaksWithAgentIT` | vazamentos #1 e #3 com MASK e com `alertOnly` | — |

### 3.3 Pontos de instrumentação no M50

| Alvo | Advice | Faz | Cuidados |
|------|--------|-----|----------|
| Método ou construtor com parâmetro `@Sensitive` (inclui o construtor canônico de records: o javac propaga a anotação do componente) | `SourceParameterAdvice` (enter) | `bridge.mark(arg, type, action, origem)` | Só tipos `CharSequence`, `char[]`, `byte[]`; ignora `null` |
| Método `@Sensitive` (inclui o accessor do record) | `SourceReturnAdvice` (exit) | marca o retorno | Idempotente: o mesmo objeto já marcado não gera nada novo |
| `org.slf4j.Logger#trace/debug/info/warn/error`, todos os overloads, nas implementações | `SinkAdvice` (enter, `@AllArguments(readOnly=false)`) | inspeciona e aplica o desfecho | `Block` pula a chamada (`skipOn`); varargs: troca o array inteiro |
| `java.lang.Throwable.<init>(String, ...)` | `SinkAdvice` (enter em construtor) | troca a mensagem antes de ser gravada | Classe do bootstrap: retransformação, sem mudar o formato da classe; em construtor não há `this` na entrada; `Block` vira mensagem genérica |

Regras para todo advice: corpo envolto em `try/catch(Throwable)` que incrementa um contador e segue; trava de reentrância por thread (`ThreadLocal<int[]>` criado no bootstrap) para não reagir ao próprio log ou exceção do agente; caminho comum (nenhum valor marcado vivo) é uma checagem de contador antes de qualquer trabalho.

### 3.4 Fluxo de cada vazamento no M50

**Vazamento #1: CPF no log**

```
POST /api/customers  {"cpf": "..."}
 └─ Jackson 3 cria Customer pelo construtor canônico
     └─ SourceParameterAdvice: bridge.mark(cpf, CPF, MASK, "demo.Customer#cpf")      → TaintEngine
 └─ CustomerController: log.info("... cpf={}", name, customer.cpf())
     └─ SinkAdvice (Logger.info): bridge.onSink(sinkIdx, args)
         └─ Slf4jLogSink.inspect(BridgeInvocation)
             ├─ argumento 2: taint().lookup(arg) → marcado (identidade)
             ├─ policy().action(origem, MASK) = MASK; severity = HIGH
             └─ Replace{2 → "***.***.***-35"} + TaintEvent(LOG, call site = CustomerController#register)
         └─ SinkAdvice troca o argumento; Logback imprime a versão mascarada
         └─ EventPipeline → TerminalReporter (linha em tempo real)
```

**Vazamento #3: senha na exceção**

```
POST /api/login  {"password": "..."}
 └─ construtor canônico de LoginRequest → mark(password, PASSWORD, MASK)
 └─ "Credenciais invalidas: ... senha=" + password      (invokedynamic: taint por identidade se perde)
 └─ new InvalidCredentialsException(msg) → super(msg) → Throwable.<init>(String)
     └─ SinkAdvice: ThrowableMessageSink.inspect
         ├─ lookup(msg) → nada (string nova)
         ├─ taint().findIn(msg) → TaintedSpan(senha)                                   (D1)
         └─ Replace{0 → msg com a senha mascarada} + TaintEvent(EXCEPTION)
 └─ Spring monta o corpo do 401 com getMessage() → já mascarado
```

**Vazamento #2: token na resposta (fica para C4.1, depois do M50)**

```
ProfileController(@Value("${demo.internal-token}") @Sensitive(type=TOKEN) String token) → mark
 └─ Jackson 3 serializa Profile → JsonGenerator.writeString(token)
     └─ HttpBodySink (C4.1): lookup por identidade → Replace com a máscara
```

### 3.5 Classloaders em runtime

```
bootstrap  ← JDK + leaktrace-bootstrap.jar (annotations, core, engine, agent.bridge)
   └─ plataforma
       └─ sistema  ← leaktrace-agent.jar (agent, rules, sinks, reporter, bytebuddy relocado)
           └─ LaunchedClassLoader do Spring Boot (fat jar) ← app, Logback, SLF4J, Jackson 3, Tomcat
```

- O advice inserido em Logback chama `LeakTraceBridge` → resolvido no bootstrap. Funciona em qualquer classloader.
- A ponte guarda referências (como interfaces do core) para os sinks e o pipeline, registradas pelo premain. A ponte não conhece classes de `sinks` nem de `agent`.
- `@Sensitive` da aplicação resolve para a cópia do bootstrap (delegação ao pai), então o agente e a aplicação enxergam a mesma anotação.

---

## 4. Ordem de implementação até o M50

Cada fase é um branch e um PR a partir do `main`, com o build completo verde e os testes da fase. Uma fase só começa quando a anterior tem PR aberto e verde (o merge pode correr em paralelo, desde que a base seja rebaseada).

| Fase | Branch | Backlog | Entrega | Gate (testes que provam) |
|------|--------|---------|---------|--------------------------|
| F0 | `feat/core-contracts-v2` | D1, D2 | `TaintedSpan`, `findIn`, `SinkPolicy`, `SinkInvocation#policy`, `FakeSinkPolicy`, fakes atualizados, ADR-004, docs | Testes dos fakes; nenhum módulo quebra |
| F1 | `feat/engine-taint` | A2.1, A2.2 | `WeakIdentityMap`, `TaintEngine`, `ContentIndex` | Identidade (duas strings iguais ≠), coleta pelo GC, concorrência (8 threads), `findIn` com limites, `lookup` nunca lança |
| F2 | `feat/rules-br` | B2.1, B2.3, B2.4, parte de B2.2 | CPF, CNPJ, cartão (Luhn), allowlist, `ServiceLoader` | ≥ 20 casos por regra; entrada adversarial de 100 KB < 50 ms; ids via `ServiceLoader` |
| F3 | `feat/reporter-terminal` | C2.1 | `TerminalReporter`, `EventFormatter` | Saída sem o marcador do `FakeRule`; resumo idempotente; fila cheia não bloqueia |
| F4 | `feat/sinks-log-exception` | C2.2, C3.1, C3.2 | `SinkSupport`, `Masker`, `Slf4jLogSink`, `ThrowableMessageSink` | MASK/BLOCK/ALERT via `FakeSinkPolicy`; varargs; erro interno → `clean()` |
| F5 | `feat/agent-skeleton` | A3.1, A2.3 | premain, `AgentArgs`, `BootstrapInjector`, `Components`, `ConfigPolicy`, `EventPipeline`, `LeakTraceBridge`, jars shaded + bootstrap, BOM completo | Jar não contém classes fora de `io/github/novaes7be/`; bootstrap jar contém só os 4 pacotes; falha no premain não derruba a JVM (teste em processo filho) |
| F6 | `feat/agent-sources` | A3.3 | `Installer` (fontes), `SourceParameterAdvice`, `SourceReturnAdvice`; demo-app com token por configuração | Com `ByteBuddyAgent.install()` no teste: parâmetro e retorno anotados ficam marcados; `@Ignore` impede; demo sobe com o agente e `PlantedLeaksTest` continua verde |
| F7 | `feat/agent-sinks` | A4.1, A4.2 | `SinkAdvice`, `BridgeInvocation`, `CallSites`, aplicação de `Replace`/`Block`, contadores | Logger de teste: argumento marcado sai mascarado; `Block` não chama o método; exceção interna não chega ao chamador |
| F8 | `feat/it-leaks-1-3` | B3.1, B4.1 | `DemoAppProcess`, `LeaksWithAgentIT` | Com agente: CPF real ausente do stdout, máscara presente, evento LOG; senha ausente do corpo do 401, evento EXCEPTION; com `alertOnly=true` os valores passam e os eventos aparecem; Java 17 e 21 no CI |

Dependências entre fases: F1, F2 e F3 são independentes entre si (podem ir em paralelo). F4 depende de F0. F5 depende de F1 a F4. F6 e F7 dependem de F5. F8 depende de F6 e F7.

---

## 5. Testes e qualidade

| Nível | Ferramenta | Onde |
|-------|------------|------|
| Unitário de biblioteca | JUnit 5 + fakes `leaktrace-core:test-fixtures` | engine, rules, sinks, reporter |
| Unitário do agente | `ByteBuddyAgent.install()` (byte-buddy-agent em escopo de teste) instrumenta classes de teste na mesma JVM | agent |
| Processo filho | `ProcessBuilder` com `java -javaagent:...` | agent (premain, falha isolada), integration-tests |
| Ponta a ponta | failsafe, demo-app real | integration-tests |

Regras adicionais:

- Teste que procura vazamento usa sempre os valores de `DemoData`/`TestData` e afirma a **ausência** do valor real e a **presença** da máscara.
- Todo teste do agente que espera um processo tem timeout (30 s) para o build não travar.
- `integration-tests` passa a depender de `demo-app` e `leaktrace-agent` no pom, para o reactor construir os dois antes.

---

## 6. Riscos técnicos

| # | Risco | Onde aparece | Mitigação |
|---|-------|--------------|-----------|
| R1 | Concatenação com `+` (indy) perde o taint por identidade | vazamento #3 | D1 (`findIn`); verificado com `javap` |
| R2 | Strings internadas (constantes) não podem ser marcadas | vazamento #2 | demo lê o token de configuração; documentado no README do agente |
| R3 | Recursão: o agente reage ao próprio log ou exceção | advices de sink | Trava de reentrância por thread na ponte; reporter não usa SLF4J |
| R4 | Advice em `Throwable` (bootstrap) quebra a JVM se houver erro de verificação | F7 | Advice mínimo, sem mudar o formato da classe; teste em processo filho antes do demo |
| R5 | Duas cópias das classes do core em classloaders diferentes (`ClassCastException`) | F5 | Core só no bootstrap jar; teste confere que o jar shaded não contém `core/` |
| R6 | Mudança de API entre Jackson 2 e 3, ou Logback | F7, C4.1 | Sinks alvo de interfaces estáveis (`org.slf4j.Logger`); HTTP por nome de classe com e sem `tools.jackson` |
| R7 | `findIn` caro sob carga | F1 | Limites (4096 valores, 64 KB, mínimo 4 caracteres); contador zero = retorno imediato; medido em A5.1 |
| R8 | Cobertura do agente abaixo de 80% | F5 a F7 | Meta de 60% justificada no pom (premain só roda em outra JVM); integration-tests cobrem o resto |
| R9 | Build sem rede (BOMs não baixados) falha | todas | CI sempre online; localmente rodar uma vez sem `-o` |
| R10 | Falso positivo de CPF em números quaisquer | F2 | Dígito verificador obrigatório; rejeitar sequências repetidas; allowlist |

---

## 7. Plano para os devs B e C após o M50

Ao fim do M50, B e C recebem um sistema que já roda de ponta a ponta. As tarefas abaixo partem de código existente, e cada uma tem um modelo para copiar.

### Dev C (sinks, reporter, starter, action, demo, docs)

Ordem recomendada:

| # | Tarefa | Ponto de partida | Critérios de aceite |
|---|--------|------------------|---------------------|
| 1 | **Revisar e assumir** `leaktrace-sinks` e `leaktrace-reporter` do M50 | PRs F3 e F4 | Revisão aprovada; dúvidas viram issue |
| 2 | **C4.1 Sink HTTP** (vazamento #2) | Modelo: `Slf4jLogSink`. Alvos: `tools.jackson.core.JsonGenerator#writeString` (Jackson 3, Boot 4) e `com.fasterxml.jackson.core.JsonGenerator#writeString` (Jackson 2); 2ª linha: `ServletOutputStream`/`PrintWriter` com `findIn` | Com agente, o token não aparece no JSON de `/api/me`; evento `HTTP_RESPONSE`; teste unitário com `FakeSinkInvocation` para cada alvo |
| 3 | **C4.2 Reporter JSON** | Modelo: `TerminalReporter` | `leaktrace-report.json` no shutdown; round-trip reconstrói os mesmos `TaintEvent`; nenhum valor real |
| 4 | **C5.1 Reporter SARIF** | Mapeamento do ADR-003 | Valida contra o JSON Schema SARIF 2.1.0; `codeFlows` (vazio enquanto não houver propagação); `partialFingerprints` sem valor |
| 5 | **C5.2 Starter Spring Boot** | `LeakTraceConfig`, `ConfigPolicy` | Propriedades `leaktrace.*` mapeadas; `ApplicationContextRunner`; README de como anexar o agente |
| 6 | **C6.1 GitHub Action** | SARIF de C5.1 | `action.yml` composite; upload via `codeql-action/upload-sarif`; comentário de resumo no PR; workflow de exemplo |
| 7 | **C6.2 Documentação de uso** | este documento, README | Quickstart, limitações (R1, R2), demo antes/depois |

### Dev B (rules, processor, integration-tests)

| # | Tarefa | Ponto de partida | Critérios de aceite |
|---|--------|------------------|---------------------|
| 1 | **Revisar e assumir** `leaktrace-rules` e `integration-tests` do M50 | PRs F2 e F8 | Revisão aprovada |
| 2 | **B2.2 Regras restantes**: `email`, `token.jwt`, `token.bearer`, `secret.api-key` | Modelo: `CpfRule`; utilitários em `Digits` | ≥ 20 casos cada; entrada adversarial < 50 ms; registradas no `ServiceLoader` |
| 3 | **B4.2 Regras como 2ª linha nos sinks** | D2 já deu `SinkPolicy#rules()` ao sink; `SinkSupport` tem o gancho | CPF reconstruído via `char[]` (sem taint) ainda é detectado no log, evento com `Origin.Kind.RULE` |
| 4 | **B5.1 Integração: vazamento #2, allowlist, `@Ignore`** | `LeaksWithAgentIT` | Depende de C4.1; allowlist e `@Ignore` suprimem eventos |
| 5 | **B3.2 + B5.2 Processor** | `@Sensitive`, `@Ignore` | Erro para `@Sensitive` em tipo não suportado; aviso para `@Sensitive` + `@Ignore`; aviso para `toString` que expõe campo sensível; testes com `JavaCompiler` em memória |
| 6 | **B6.1 Suíte de regressão** | `DemoAppProcess` | Matriz 3 vazamentos × MASK/BLOCK/ALERT × alert-only; resposta sem dado sensível idêntica com e sem agente |
| 7 | **B6.2 Catálogo de regras** | regras existentes | Tabela no README de `rules`: id, tipo, severidade, máscara, exemplos sintéticos |

### Dev A depois do M50 (para completar o quadro)

A5.1 benchmark (inclui o custo de `findIn`), leitor YAML (com SnakeYAML relocado), A3.2 propagação precisa opcional (preenche `propagationPath`), A5.2 publicação no Central, A6.1 Java 25 no CI, A6.2 release 0.1.0.

### Pontos de sincronização

| Quando | Quem | O quê |
|--------|------|-------|
| Antes de F0 | A, B, C | Aprovar D1 e D2 (contratos) e ADR-004 |
| Fim de F4 | C | Revisar `sinks` e `reporter` |
| Fim de F8 (M50) | A, B, C | Demo ao vivo do M50; B e C assumem seus módulos; ajustar BACKLOG |
| C4.1 pronto | B | Liberado B5.1 |
| C5.1 pronto | C | Liberado C6.1 |

---

## 8. Checklist para não errar

Antes de abrir cada PR:

- [ ] O branch parte do `main` atualizado e toca só os módulos da fase.
- [ ] `./mvnw clean verify` verde (enforcer, Checkstyle, testes, JaCoCo).
- [ ] Nenhuma classe nova fora do pacote do módulo; implementações registradas em `META-INF/services`.
- [ ] Nada de `System.out`/`err` fora do reporter; nada de ByteBuddy fora do agent.
- [ ] Todo código no caminho instrumentado está em `try/catch(Throwable)` e passa pela trava de reentrância.
- [ ] Testes usam só valores de `DemoData`/`TestData` e afirmam a ausência do valor real.
- [ ] Contrato do core não mudou além do aprovado em D1/D2.
- [ ] README do módulo e, se mudou comportamento, ARQUITETURA/MAPA/BACKLOG atualizados no mesmo PR.
