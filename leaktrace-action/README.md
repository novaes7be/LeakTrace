# leaktrace-action

- Responsabilidade: GitHub Action que publica o SARIF e comenta o resumo no PR.
- Dono: C
- API pública: `uses: novaes7be/LeakTrace/leaktrace-action@<ref>` (tag `v1` quando houver release).
- Depende de: nenhuma dependência Java. Script em Python (biblioteca padrão, Python do runner).

## O que faz

1. Lê o SARIF gravado pelo agente (`-Dleaktrace.report.sarif=<caminho>`).
2. Mapeia `pacote/Arquivo.java` para o caminho do arquivo no repositório (prefere `src/main`; ambíguo ou ausente fica como está).
3. Call site fora do repositório (código de biblioteca, como o serializer do Jackson): aponta o resultado para o primeiro passo do fluxo que está no repositório (em geral a origem anotada) e guarda o call site em `properties.callSite`.
4. Publica no Code Scanning (`github/codeql-action/upload-sarif`, categoria `leaktrace`).
5. Comenta o resumo no PR e atualiza o mesmo comentário a cada execução. O resumo não traz valores, nem mascarados.
6. Opcional: falha o job a partir de uma severidade (`fail-on`).

## Uso

```yaml
permissions:
  contents: read
  security-events: write   # upload
  pull-requests: write     # comentário

steps:
  # ... build e testes com -javaagent:leaktrace-agent.jar -Dleaktrace.report.sarif=leaktrace.sarif
  - uses: novaes7be/LeakTrace/leaktrace-action@main
    with:
      sarif: leaktrace.sarif
      fail-on: HIGH        # NONE (padrão), LOW, MEDIUM, HIGH, CRITICAL
```

| Entrada | Padrão | Descrição |
|---------|--------|-----------|
| `sarif` | `leaktrace.sarif` | SARIF do agente |
| `upload` | `true` | publica no Code Scanning |
| `comment` | `true` | comenta no PR (em PR de fork, falha sem derrubar o job) |
| `fail-on` | `NONE` | severidade mínima para falhar |
| `category` | `leaktrace` | categoria do upload |
| `token` | `github.token` | token do comentário |

Saídas: `results` (vazamentos distintos) e `sarif` (SARIF publicado, com caminhos do repositório).

Exemplo real: `.github/workflows/leaktrace-demo.yml` roda o demo com o agente (`demo-app/scripts/run-with-agent.sh`) e usa a Action.

## Testes

```bash
python3 -m unittest discover -s leaktrace-action/tests -v
```

Rodam no CI (job Java 21).
