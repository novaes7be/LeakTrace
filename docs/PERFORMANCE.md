# Desempenho

Overhead medido do LeakTrace (backlog A5.1). Meta do [PLANO](PLANO.md): p99 de requisição do demo-app até +15% com o agente.

Ambiente: Apple M3, 8 CPUs, macOS, OpenJDK 25.0.4.1, 2026-12-12. O gerador de carga roda na mesma máquina.

## Como reproduzir

```bash
./mvnw -q -pl benchmarks -am package -DskipTests
java -jar benchmarks/target/benchmarks.jar          # jmh e carga (~10 min)
java -jar benchmarks/target/benchmarks.jar jmh      # só JMH
java -jar benchmarks/target/benchmarks.jar load     # só carga no demo
java -Dbench.quick=true -jar benchmarks/target/benchmarks.jar   # rodada curta, só para validar
```

O módulo `benchmarks` não roda no CI nem é publicado.

## Resumo

- **Caminho comum (sem dado sensível):** cada chamada de log custa ~0,3 µs a mais com mensagem curta e ~6 µs por KB de texto. `String#concat` e `StringBuilder#append` não mudam, porque a propagação não é instrumentada (ADR-004).
- **Fonte `@Sensitive`:** ~1 µs por valor marcado, uma vez por valor, não por chamada de sink.
- **Requisição HTTP no demo:**
  - O p50 sobe de 0 a 0,03 ms.
  - O throughput cai até ~11% no endpoint que vaza: o terminal imprime cada achado.
  - A diferença no p99 ficou dentro do ruído desta máquina, ±30% entre execuções. Não dá para afirmar nem refutar a meta de +15% no p99 com esta medição.

## JMH

### Inspeção no sink LOG, sem agente

O trabalho que o advice faz por chamada de log: motor real com 1000 valores marcados vivos, regras reais (CPF, CNPJ, cartão) e o sink SLF4J.

| Caso | ns/op |
|------|------:|
| `cleanShort`: `"pedido {} status {}"`, sem dado sensível | 265 |
| `cleanLong`: ~1 KB sem dado sensível (com 120 dígitos) | 6 624 |
| `taintedByIdentity`: argumento é o valor marcado | 154 |
| `taintedByContent`: valor marcado concatenado na mensagem | 782 |
| `ruleOnly`: CPF sem anotação, achado pela regra | 406 |

### Mesmo código com e sem `-javaagent`

Logger NOP do SLF4J, para isolar o custo do agente. Com o agente, 1000 valores marcados vivos.

| Caso | sem agente (ns/op) | com agente (ns/op) | diferença |
|------|-----:|-----:|-----:|
| `logClean`: log curto sem dado sensível | 0,8 | 298,9 | +298 |
| `logCleanLong`: log de ~1 KB sem dado sensível | 0,6 | 5 845 | +5 845 |
| `concat` | 3,3 | 3,3 | 0 |
| `append` | 9,2 | 9,9 | +0,6 |
| `sensitiveSource`: construir record com `@Sensitive` | 4,7 | 1 029,5 | +1 025 |

## Carga no demo-app

10 000 requisições por endpoint, 8 clientes concorrentes, 15 000 de aquecimento por endpoint. São 5 rodadas por modo, alternando sem e com agente, cada rodada numa JVM nova e com a ordem dos endpoints invertida a cada rodada. A tabela mostra a mediana das rodadas e a faixa do p99.

- `/api/products`: controle sem dado sensível (log + JSON).
- `/api/me`: vazamento #2, mascarado e reportado no terminal a cada requisição.

| Endpoint | p50 sem | p50 com | p99 sem | p99 com | Δ p99 | p99 sem (faixa) | p99 com (faixa) | req/s sem | req/s com |
|----------|----:|----:|----:|----:|----:|----:|----:|----:|----:|
| `/api/products` | 0,22 ms | 0,22 ms | 0,71 ms | 0,49 ms | −30,9% | 0,52–0,98 | 0,45–0,94 | 32 444 | 33 009 |
| `/api/me` | 0,20 ms | 0,23 ms | 0,49 ms | 0,54 ms | +11,4% | 0,46–0,56 | 0,48–0,62 | 36 732 | 32 699 |

Δ p99 de execuções anteriores, com o mesmo código: `/api/products` +24,0% e +20,3%; `/api/me` +3,2% e −7,4%. Nas duas, o p99 base de `/api/products` variou entre 0,61 e 1,10 ms. A faixa com agente se sobrepõe à faixa sem agente em todas as execuções.

Para afirmar ±15% no p99 é preciso medir com o gerador de carga em outra máquina, ou com mais rodadas numa máquina dedicada.

## O que a medição mudou no código

A primeira rodada mostrou ~20 µs por chamada de log curta e ~180 µs por KB. Três correções:

| Onde | Problema | Correção | Efeito |
|------|----------|----------|--------|
| `ContentIndex` (taint-engine) | busca por conteúdo copiava o índice sob lock e fazia um `indexOf` por valor vivo: O(valores × texto) | hash rolante (Rabin-Karp) sobre tabela por prefixo, leitura em paralelo | log curto: 20 µs → 0,2 µs |
| `ContentIndex` | o mesmo conteúdo marcado várias vezes (o mesmo CPF a cada requisição) ou prefixos fixos (`sk_live_`) caíam no mesmo balde, e remover o mais antigo percorria a lista | conteúdo e taint iguais ocupam uma entrada; prefixo de 16 caracteres para valores longos; listas duplamente ligadas | marcação: 8,5 µs → 1 µs |
| `PatternRule` (rules) | três regex sobre o texto inteiro: ~7 µs por regra por KB | regex só nas sequências de dígitos e separadores com dígitos suficientes (resultado idêntico, provado em teste) | 1 KB: ~22 µs → ~3,7 µs nas regras |
| `CardRule` (rules, B4.2) | timestamps em ms passam no Luhn 1 vez em 10 | primeiro dígito 2 a 6 | sem falso positivo em logs comuns |

## Limites desta medição

- Gerador de carga e aplicação na mesma máquina: o p99 abaixo de 1 ms oscila mais que o efeito medido.
- Benchmarks com logger NOP medem só o custo do agente, não o de um appender real (que costuma ser maior que o do agente).
- O reporter de terminal imprime cada achado; numa aplicação que vaza em toda requisição, esse é o custo dominante. Ainda não há opção para desligar o terminal.
