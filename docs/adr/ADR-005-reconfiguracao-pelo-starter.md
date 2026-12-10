# ADR-005: Starter Spring Boot reconfigura o agente em runtime

- Status: Aceito
- Data: 2026-12-10
- Dono: C (starter), A (agente)

## Contexto

O agente sobe no `premain`, antes do Spring, e só conhece os argumentos do `-javaagent`. O starter mapeia `leaktrace.*` para `LeakTraceConfig`, mas sem um caminho até o agente essas propriedades não teriam efeito.

## Decisão

Ao subir o contexto, o starter entrega o `LeakTraceConfig` ao agente por reflexão em `LeakTraceBridge.reconfigure(LeakTraceConfig)`, que fica no bootstrap. O agente troca de forma atômica a política (`SinkPolicy`) e o filtro do pipeline (severidade mínima e allowlist); motor, sinks e reporters continuam os mesmos.

- Precedência: argumento passado explicitamente no `-javaagent` vence a propriedade de mesmo nome; o resto vem do Spring. Regras e allowlist só vêm do Spring.
- Sem agente, ou com o agente inativo, o starter não faz nada. Falha na entrega vira aviso, nunca exceção.
- Configuração inválida (regra duplicada, allowlist sem justificativa, enum inválido) falha a subida do contexto, como qualquer propriedade Spring inválida.
- Nenhum contrato do core muda: `LeakTraceConfig` já existia e é a moeda da entrega.

## Consequências

- Positivas: configuração no `application.properties`/YAML do app, com autocompletar no IDE; um único jar de agente para todos os apps.
- Negativas: eventos antes da subida do contexto usam a configuração dos argumentos; a ponte ganha uma API pública chamada por reflexão (agente e starter precisam ser da mesma versão).

## Alternativas consideradas

- Só expor o bean `LeakTraceConfig`: simples, mas as propriedades não teriam efeito.
- Agente ler o `application.properties` no `premain`: duplicaria a resolução de propriedades do Spring (perfis, variáveis de ambiente, config server).
