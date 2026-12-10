# ADR-004: Busca de taint por conteúdo e política entregue ao sink

- Status: Aceito (tech lead, 2026-12-10); aprovação dos três devs na revisão do PR
- Data: 2026-12-10
- Donos: A (core, taint-engine), C (sinks)
- Complementa: [ADR-001](ADR-001-rastreio-por-identidade.md) (não o substitui)

## Contexto

1. **Taint perdido na concatenação.** O vazamento #3 do demo monta a mensagem com `"... senha=" + password`. Desde o Java 9, o javac compila `+` para `invokedynamic makeConcatWithConstants` (conferido com `javap` em `LoginController`). A string resultante não passa por `String.concat` nem por `StringBuilder`, então o rastreio por identidade com propagação instrumentada (ADR-001, tarefa A3.2) não a veria. O mesmo vale para `String.format`, `MessageFormat` e serializadores.
2. **Sink sem política.** Para montar o `SinkOutcome` o sink precisa da ação efetiva (com `alert-only` e overrides por regra), da severidade efetiva e das regras ativas para varrer texto. Nenhum contrato dava isso ao sink (pendência B4.2 do backlog).

## Decisão

### D1: `TaintLookup.findIn(CharSequence)`

O motor responde, além de "este objeto está marcado?", a pergunta "quais valores marcados e ainda vivos aparecem literalmente neste texto?". O resultado é uma lista de `TaintedSpan(start, end, info)`: posições e taint, nunca o conteúdo.

- Só valores `CharSequence` com pelo menos `TaintLookup.MIN_CONTENT_LENGTH` (4) caracteres.
- Ordem por posição, sem sobreposição: vence o que começa antes e, empatado, o mais longo.
- A implementação pode limitar o custo (valores varridos, tamanho do texto). Limites iniciais do motor: 4096 valores vivos mais recentes, 64 KB de texto. Medidos em A5.1.
- A identidade continua sendo a regra para **marcar**: só objetos marcados viram chaves. A busca por conteúdo só é usada para **encontrar** esses valores na saída.

### D2: `SinkPolicy` e `SinkInvocation.policy()`

```java
public interface SinkPolicy {
    List<Rule> rules();
    Action action(Origin origin, Action declared);
    Severity severity(Origin origin, SensitiveType type);
    static Severity defaultSeverity(SensitiveType type);
}
```

- Ação: `alert-only` > `rules[].action` (só origem RULE) > ação declarada no `@Sensitive`.
- Severidade: origem RULE → `rules[].severity` > `Rule#defaultSeverity()`; fonte anotada → tabela por tipo (PASSWORD, TOKEN, API_KEY: CRITICAL; CPF, CNPJ, CREDIT_CARD: HIGH; demais: MEDIUM).
- O agente implementa a política a partir de `LeakTraceConfig`. Allowlist e severidade mínima continuam no pipeline de eventos, depois do sink.

## Consequências

- Positivas: o vazamento #3 e qualquer saída montada por concatenação, formatação ou serialização passam a ser detectáveis sem instrumentar `String`; a tarefa A3.2 deixa o caminho crítico e vira melhoria opcional (preenche `propagationPath`). Os sinks ficam completos sem depender de outros módulos.
- Negativas: custo de `findIn` proporcional a (valores vivos) × (tamanho do texto), mitigado pelos limites; eventos achados por conteúdo têm `propagationPath` vazio; valores com menos de 4 caracteres não são encontrados por conteúdo.
- Contrato: `TaintLookup` deixa de ser `@FunctionalInterface` (ganhou um segundo método). Implementações existentes: só os fakes, atualizados no mesmo PR.

## Alternativas consideradas

- Instrumentar `StringConcatFactory`: as estratégias geram classes ocultas em runtime e mudam entre versões do JDK; frágil.
- Exigir `-XDstringConcat=inline` na compilação da aplicação: depende do build do usuário; inaceitável para um agente.
- Sink só detecta e o agente aplica a política: exigiria mudar `SinkOutcome` e tirar do sink o conhecimento de como mascarar o próprio payload; mudança maior.
