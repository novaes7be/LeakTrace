# Backlog: semanas 2 a 6

Cada tarefa vira um PR. Id: `<dev><semana>.<n>`. Critérios de aceite são verificados por teste automatizado, salvo indicação. Toda tarefa também cumpre a definição de pronto do [PLANO.md](PLANO.md). Dependências entre tarefas aparecem em "Depende de".

Regra para todas: dados de teste sintéticos; nada de valor real em saída; o agente nunca derruba a aplicação.

---

## Semana 2: peças isoladas

Marco: motor, regras e reporter de terminal funcionando em testes unitários, só com os fakes do core.

### A2.1 `WeakIdentityMap` (taint-engine)
- [x] Chave comparada por `==` e `System.identityHashCode`; duas `String` com mesmo conteúdo são chaves distintas.
- [x] Entrada some depois que a chave é coletada (teste com `System.gc()` + `ReferenceQueue`, tolerante a timing).
- [x] Seguro para acesso concorrente (teste com N threads fazendo put/get sem perda nem exceção).
- [x] Sem dependências externas.

### A2.2 `TaintEngine` (taint-engine). Depende de A2.1
- [x] Implementa `TaintLookup`.
- [x] `mark(Object, TaintInfo)`, `propagate(Object from, Object to, PropagationStep)` acrescenta o passo ao caminho.
- [ ] Não marca `null`, strings internadas (`s == s.intern()`) nem tipos primitivos em caixa. *(M50: `null` e caixas feito; strings internadas não, pois `intern()` altera o pool da JVM. Mitigação: segredos vêm de configuração, ver README do engine.)*
- [x] `lookup` nunca lança exceção.

### A2.3 Publicar `leaktrace-bom` com todos os artefatos (bom)
- [ ] BOM lista todos os módulos publicáveis; teste de build (projeto de exemplo em `src/it` ou verificação de pom) resolve versões só pelo BOM. *(M50: lista completa feita; falta o teste de build.)*

### B2.1 Regras de documento BR (rules)
- [x] `br.cpf`: aceita com e sem pontuação; valida dígitos verificadores; rejeita sequências repetidas (`000.000.000-00`).
- [x] `br.cnpj`: idem, com dígitos verificadores.
- [x] `mask` mantém só os 2 últimos dígitos.
- [x] Teste de propriedade/tabela com ≥ 20 casos válidos e inválidos sintéticos.

### B2.2 Regras de cartão, e-mail e segredo (rules)
- [x] `card.pan`: 13–19 dígitos, Luhn obrigatório, aceita espaços/hífens.
- [ ] `email`, `token.jwt` (três segmentos base64url com header JSON válido), `token.bearer`, `secret.api-key` (prefixos conhecidos configuráveis).
- [x] Nenhum regex com backtracking catastrófico: teste com entrada de 100 KB adversarial termina em < 50 ms.

### B2.3 Allowlist (rules)
- [x] `AllowlistMatcher` casa `AllowlistEntry` por glob em `classe#metodo` e, opcionalmente, por `ruleId`.
- [x] Testes com `TestData`/`FakeRule`.

### B2.4 `ServiceLoader` das regras (rules)
- [x] `META-INF/services/io.github.novaes7be.leaktrace.core.rule.Rule` registra todas as regras; teste carrega via `ServiceLoader` e confere os ids.

### C2.1 Reporter de terminal (reporter)
- [x] Uma linha por evento em tempo real: severidade, tipo, valor mascarado, sink e call site.
- [x] `close()` imprime resumo agrupado por tipo e sink; idempotente.
- [x] `report` não bloqueia: fila limitada + thread daemon; eventos excedentes são contados e mostrados no resumo.
- [x] Teste garante que nenhum caractere do `FakeRule.DEFAULT_MARKER` aparece na saída.

### C2.2 `SinkSupport` (sinks)
- [x] Helper que, dada uma `SinkInvocation`, consulta `TaintLookup` em cada argumento e monta `TaintEvent`s com valor mascarado.
- [x] Converte a ação em `SinkOutcome` (`MASK` → `Replace`, `BLOCK` → `Block`, `ALERT` → `Proceed`).
- [x] Erro interno → `SinkOutcome.clean()` (teste com `TaintLookup` que lança).

---

## Semana 3: agente e primeiros sinks

Marco: o demo-app sobe com o agente sem quebrar; fontes `@Sensitive` são marcadas e propagadas.

### A3.1 Esqueleto do agente (agent)
- [x] `premain` e `agentmain`; argumento `config=<caminho>`. *(Sem `config=`, usa `leaktrace.yml` do diretório de trabalho se existir.)*
- [x] Jar shaded com ByteBuddy e Jackson relocados para `io.github.novaes7be.leaktrace.shaded.*`; teste confere que nenhuma classe fora de `io/github/novaes7be/` existe no jar.
- [x] Carrega `LeakTraceConfig` de YAML; arquivo ausente → `defaults()`; YAML inválido → aviso e `defaults()`, sem derrubar. *(`YamlConfig`, SnakeYAML Engine relocado; chave desconhecida também conta como inválido.)*
- [x] Shutdown hook chama `Reporter#close()`.

### A3.2 Bootstrap e propagação (agent). Depende de A2.2, A3.1
- **Mudança (ADR-004):** fora do caminho crítico. A injeção no bootstrap passa para A3.1; a propagação em `String`/`StringBuilder` vira melhoria opcional que só preenche `propagationPath`.
- [x] Classes do motor injetadas no bootstrap.
- [ ] Advice em `String.concat`, `StringBuilder.append/toString`, `String.valueOf`, `String.format`, `substring`.
- [ ] Teste: valor marcado → concatenado → `lookup` do resultado traz o `PropagationStep`.
- [ ] Exceção dentro do advice não chega à aplicação (teste com motor que lança).

### A3.3 Marcação de fontes `@Sensitive` (agent). Depende de A3.2
- [ ] Leitura de campo, accessor de record, getter e parâmetro anotados marca o valor com tipo e ação da anotação. *(M50: parâmetro, construtor, accessor de record e método anotado; falta leitura de campo.)*
- [x] `@Ignore` impede a marcação.
- [x] Demo-app sobe com o agente e `PlantedLeaksTest` continua verde (agente ainda não age nos sinks).

### B3.1 Harness de integração (integration-tests). Depende de A3.1
- [x] Sobe o `demo-app` em processo separado com `-javaagent` do jar recém-construído (failsafe).
- [x] Captura stdout/stderr e relatórios; utilitário para fazer as 3 requisições do demo.
- [x] Roda no CI em Java 17 e 21.

### B3.2 Processor: validações básicas (processor)
- [x] Erro de compilação: `@Sensitive` em tipo que não é `CharSequence`, `char[]`, `byte[]` ou wrapper de dado. *(Wrappers (`Optional`, tipos de valor) também dão erro: o agente não os marca, aceitar seria prometer rastreio que não existe.)*
- [x] Aviso: `@Sensitive` e `@Ignore` no mesmo elemento. *(Também avisa `@Sensitive` em campo de classe comum, que o agente ainda não rastreia.)*
- [x] Testes com `javax.tools.JavaCompiler` em memória. *(`LeakTraceProcessorTest`.)*

### C3.1 Sink LOG (sinks). Depende de C2.2
- [ ] `InterceptionPoint`s para SLF4J `Logger` (todos os níveis, com e sem argumentos), Logback `Appender`, `System.out/err` `PrintStream.print*`. *(M50: SLF4J `Logger`; `Appender` e `PrintStream` pendentes, ver PLANO-DETALHADO.)*
- [ ] Argumentos de formato (`{}`) e mensagem final são inspecionados. *(M50: formato e argumentos, por identidade e por conteúdo; mensagem final formatada pendente, vem com o `Appender`.)*
- [x] Testes unitários com `FakeSinkInvocation`/`FakeTaintLookup`.

### C3.2 Sink EXCEPTION (sinks). Depende de C2.2
- [ ] Intercepta construtores de `Throwable` com mensagem e `getMessage`. *(M50: construtores; `getMessage` pendente, para mensagens sobrescritas.)*
- [x] `MASK` substitui a mensagem; `BLOCK` troca por mensagem genérica (não impede a exceção em si).

---

## Semana 4: ponta a ponta

Marco: vazamentos #1 (CPF no log) e #3 (senha na exceção) detectados e mascarados no demo-app com o agente.

### A4.1 Ligar sinks ao agente (agent). Depende de A3.2, C3.1
- [x] Cada `InterceptionPoint` vira matcher ByteBuddy; `SinkInvocation` sem cópia de argumentos.
- [x] Aplica `SinkOutcome`: `Replace` troca argumentos, `Block` não executa o método (retorno padrão do tipo), `Proceed` segue.
- [x] Pipeline de eventos aplica `minimumSeverity`, allowlist, overrides de severidade e `alertOnly`.

### A4.2 Contador de falhas internas (agent)
- [ ] Toda falha capturada em advice incrementa contador por ponto; resumo mostra os contadores (via reporter). *(M50: contador global `LeakTraceBridge.errorCount()` e `-Dleaktrace.debug=true`; falta por ponto e no resumo.)*

### B4.1 Integração: vazamentos #1 e #3 (integration-tests). Depende de B3.1, A4.1, C3.1, C3.2
- [x] Com agente: o CPF real não aparece no stdout; aparece a versão mascarada e um evento LOG.
- [x] Com agente: a senha errada não aparece no corpo do 401; evento EXCEPTION reportado.
- [x] Com `alert-only: true`: valores passam e eventos são reportados.

### B4.2 Regras como segunda linha nos sinks (rules + sinks, em par com C). Depende de B2.4, C2.2
- [x] Decisão de contrato resolvida no ADR-004: o sink recebe as regras ativas por `SinkInvocation.policy().rules()`.
- [x] Sinks varrem o payload textual com as `Rule`s ativas; achado gera evento com `Origin.Kind.RULE`. *(`SinkSupport`, todos os sinks; vazamento #6 do demo.)*
- [x] Teste: CPF construído via `char[]` (sem taint) ainda é detectado no log. *(`RuleSecondLineTest`, `LeaksWithAgentIT`.)*

### C4.1 Sink HTTP_RESPONSE (sinks). Depende de C2.2
- [ ] Intercepta escrita no corpo (Servlet `ServletOutputStream`/`PrintWriter`) e serialização Spring (`HttpMessageConverter#write`). *(Parcial: Jackson 2 e 3 (`http.jackson`) e Servlet (`http.servlet`: `ServletOutputStream` e o writer do Tomcat). Pendentes: writers de Jetty/Undertow; call site da escrita pelo writer aponta para o wrapper do Spring, não para o controller.)*
- [x] Headers de resposta inspecionados. *(`http.header`: `setHeader`/`addHeader` com valor `String`; `setIntHeader`/`setDateHeader` não carregam texto.)*

### C4.2 Reporter JSON (reporter)
- [x] Grava `leaktrace-report.json` no shutdown (caminho configurável) com todos os eventos. *(Caminho por `-Dleaktrace.report.json`; quando houver YAML (A3.1), pode virar campo de config, o que muda `LeakTraceConfig`: decidir com os 3 devs.)*
- [x] Teste de round-trip: JSON lido de volta reconstrói os mesmos `TaintEvent`.

---

## Semana 5: integração e saída para CI

Marco: os três vazamentos detectados; SARIF válido; starter funcionando; overhead medido.

### A5.1 Benchmark de overhead (agent)
- [x] JMH para propagação (`concat`, `append`) e sink LOG, com e sem agente. *(Módulo `benchmarks`.)*
- [x] Carga no demo-app (ex.: 10k requisições) com p50/p99 com e sem agente, registrada em `docs/PERFORMANCE.md`.
- [ ] Meta do PLANO atingida ou ADR explicando o desvio e o plano. *(p50 dentro; p99 inconclusivo: o ruído da máquina (±30%) supera a meta. Falta medir com gerador de carga separado, ver PERFORMANCE.md.)*

### A5.2 Preparar publicação (bom, agent, raiz)
- [x] `sources`, `javadoc` e assinatura GPG em perfil `release`; `central-publishing-maven-plugin` configurado. *(Também no `leaktrace-bom`, que não herda do parent; workflow `release.yml` por tag; passo a passo em `docs/RELEASE.md`.)*
- [ ] Namespace `io.github.novaes7be` verificado no Central Portal (manual, registrar no PR).
- [x] Dry-run de deploy sem erros. *(Local, com versão 0.1.0 numa cópia, sem assinatura nem envio: `sources` e `javadoc` gerados em todos os módulos publicáveis. A validação final do bundle acontece no Central Portal, com publicação manual.)*

### B5.1 Integração: vazamento #2 e allowlist (integration-tests). Depende de C4.1
- [x] Com agente: token interno não aparece no JSON de `/api/me`; evento HTTP_RESPONSE reportado. *(`LeaksWithAgentIT`.)*
- [x] Entrada de allowlist para o call site suprime o evento. *(`SpringStarterIT`, via `leaktrace.allowlist`.)*
- [x] `@Ignore` no demo suprime o evento. *(No método que chama o log, `AuditTrail`; linha intacta e sem evento. Em campo, só impede a marcação: ADR-006.)*

### B5.2 Processor completo (processor)
- [x] Processor registrado em `META-INF/services`; demo-app compila com ele ativo. *(No demo, nomeado em `annotationProcessors`: o JDK 23+ não descobre processors do classpath sozinho.)*
- [x] Aviso quando classe com `@Sensitive` sobrescreve `toString` expondo o campo (heurística documentada). *(Corpo de `toString()` cita o campo, o accessor ou o getter; ver `ToStringCheck`.)*

### C5.1 Reporter SARIF (reporter). Depende de C4.2
- [x] Gera SARIF 2.1.0 conforme mapeamento do ADR-003, com `codeFlows` e `partialFingerprints`.
- [x] Validado contra o JSON Schema oficial em teste.
- [x] Nenhum `snippet`; mensagem só com valor mascarado.

### C5.2 Spring Boot starter (spring-boot-starter)
- [x] Propriedades `leaktrace.*` mapeadas para `LeakTraceConfig` (mesmos nomes do YAML), com metadata para autocompletar.
- [x] Teste com `ApplicationContextRunner`.
- [x] README explica como anexar o agente em apps Spring Boot.

---

## Semana 6: release

Marco: 0.1.0 publicado no Maven Central; Action usável em outro repositório.

### A6.1 Robustez multi-JDK (agent)
- [x] CI com Java 17, 21 e 25 para agent e integration-tests. *(Build completo nas três versões.)*
- [x] Teste de aplicação com ByteBuddy próprio em outra versão (sem conflito graças à relocação). *(`OwnByteBuddyIT`: app com ByteBuddy 1.18.11, agente com o relocado.)*

### A6.2 Release 0.1.0 (raiz)
- [ ] Tag `v0.1.0`, artefatos no Central, notas de release.
- [ ] `leaktrace-bom` importável por um projeto externo de exemplo.

### B6.1 Suíte de regressão (integration-tests)
- [ ] Matriz de cenários (3 vazamentos × MASK/BLOCK/ALERT × alert-only) roda no CI.
- [ ] Teste de que o agente não altera respostas sem dado sensível (comparação byte a byte com e sem agente).

### B6.2 Catálogo de regras (rules, docs)
- [ ] Tabela de regras com id, tipo, severidade padrão, exemplos sintéticos e formato da máscara em `leaktrace-rules/README.md`.

### C6.1 GitHub Action (action). Depende de C5.1
- [x] `action.yml` (composite) que publica o SARIF via `github/codeql-action/upload-sarif` e comenta o resumo no PR.
- [x] Workflow de exemplo neste repositório usando a Action no demo-app.

### C6.2 Documentação de uso (docs, README)
- [x] README raiz com quickstart (agente em app qualquer e via starter), configuração, saídas e limitações.
- [x] `demo-app/README.md` com o passo a passo antes/depois do agente.
- [x] PLANO, ARQUITETURA, MAPA e docs/GUIA.md revisados e consistentes com o código.
