# ADR-006: `@Ignore` no call site do sink

- Status: Aceito
- Data: 2026-12-12
- Dono: A (agente), B (regras)

## Contexto

O Javadoc de `@Ignore` prometia duas coisas: suprimir eventos de sinks chamados de um método ou tipo anotado, e fazer as regras ignorarem um campo anotado. Só a primeira metade do uso como fonte existia (`@Ignore` impede a marcação de `@Sensitive`). Um caso real é a trilha de auditoria que precisa gravar o documento completo num log protegido.

## Decisão

- **Método ou tipo que chama o sink:** a ponte do agente lê o `@Ignore` do frame do call site (o mesmo frame já usado em `CodeLocation`). Também lê o do método que contém a lambda e o das classes envolventes. Se todos os eventos da chamada são de tipos ignorados, a chamada segue **sem alteração e sem evento**. Se só parte for, os demais são reportados e o desfecho (máscara, bloqueio) vale para a chamada inteira.
- Diferente da allowlist, que continua mascarando e só deixa de reportar: o `@Ignore` é uma exceção declarada no código, com justificativa obrigatória.
- Vale só o frame que chama o sink diretamente, não quem chamou esse método. Assim o `@Ignore` não vaza para chamadas profundas sem querer.
- **Campo ou parâmetro:** as regras não passam a ignorar o valor. Isso exigiria o motor guardar valores ignorados e mudar `TaintLookup`/`TaintInfo` (contrato). O Javadoc foi corrigido; falso positivo de regra se resolve com `@Ignore` no método ou com a allowlist.
- Nenhum contrato do core muda.

## Consequências

- Positivas: exceção explícita e auditável no próprio código; custo zero quando não há achado (a pilha só é percorrida quando há evento, como já era para o call site).
- Negativas: leitura de anotação por reflexão em cada achado (custo pequeno perto do `StackWalker`); frame ilegível (classe incompleta) cai no comportamento padrão, que é reportar.

## Alternativas consideradas

- `@Ignore` só suprimir o evento, como a allowlist: o valor sairia mascarado, inútil para quem anotou justamente porque precisa do valor.
- Considerar toda a pilha: um `@Ignore` num controller silenciaria qualquer log chamado dali, inclusive de bibliotecas.
