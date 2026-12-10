# leaktrace-reporter

- Responsabilidade: saída dos eventos: terminal em tempo real, resumo no shutdown, JSON e SARIF (ADR-003). Único módulo que escreve no terminal.
- Dono: C
- API pública: implementações de `Reporter`.
- Depende de: leaktrace-core, leaktrace-annotations.

## Reporters

| id | Saída | Quando |
|----|-------|--------|
| `terminal` | `System.err`: uma linha por evento e resumo | tempo real; resumo no shutdown |
| `json` | `leaktrace-report.json` (todos os eventos) | no shutdown |
| `sarif` | SARIF 2.1.0 (ADR-003), um resultado por vazamento distinto | no shutdown, se ligado |

Caminho do JSON: `-Dleaktrace.report.json=<caminho>` (padrão: `leaktrace-report.json` no diretório atual; `off` desliga). Limite de 10 000 eventos em memória; o excedente é contado em `dropped`.

O formato (versão 1) está documentado em `JsonReport`, que também lê o arquivo de volta (`JsonReport.read`), para o SARIF e a GitHub Action. Só valores mascarados.

SARIF: desligado por padrão; liga com `-Dleaktrace.report.sarif=<caminho>`. Validado em teste contra o schema oficial da OASIS (`src/test/resources/sarif`). O `uri` é `pacote/Arquivo.java`, relativo à raiz de fontes; a Action mapeia para o caminho no repositório.
