# leaktrace-spring-boot-starter

- Responsabilidade: configurar o LeakTrace em apps Spring Boot (propriedades `leaktrace.*`), entregando a configuração ao agente em runtime (ADR-005).
- Dono: C
- API pública: auto-configuração; pacote `io.github.novaes7be.leaktrace.spring`.
- Depende de: leaktrace-core, spring-boot-autoconfigure (Boot 4). Módulo de montagem.

O starter não detecta nada sozinho: a detecção é do agente. Sem `-javaagent`, ele não faz nada.

## 1. Dependência

```xml
<dependency>
    <groupId>io.github.novaes7be</groupId>
    <artifactId>leaktrace-spring-boot-starter</artifactId>
    <version>${leaktrace.version}</version>
</dependency>
```

## 2. Anexar o agente

| Como roda | Onde pôr o agente |
|-----------|-------------------|
| `java -jar app.jar` | `java -javaagent:leaktrace-agent.jar -jar app.jar` |
| `./mvnw spring-boot:run` | `-Dspring-boot.run.jvmArguments="-javaagent:/caminho/leaktrace-agent.jar"` |
| Gradle `bootRun` | `bootRun { jvmArgs("-javaagent:/caminho/leaktrace-agent.jar") }` |
| Docker, Kubernetes | `JAVA_TOOL_OPTIONS=-javaagent:/app/leaktrace-agent.jar` |
| Testes (`@SpringBootTest`) | surefire/failsafe `<argLine>-javaagent:...</argLine>` |

Saídas em arquivo continuam por propriedade de sistema: `-Dleaktrace.report.json=...`, `-Dleaktrace.report.sarif=...` (ver `leaktrace-reporter`).

## 3. Propriedades

```properties
# Só reporta, nunca altera a saída (bom para começar em produção)
leaktrace.alert-only=true
leaktrace.minimum-severity=MEDIUM

# Ajustes por regra
leaktrace.rules[0].id=br.cnpj
leaktrace.rules[0].enabled=false
leaktrace.rules[1].id=br.cpf
leaktrace.rules[1].action=BLOCK

# Exceção conhecida: glob em classe#metodo do call site, justificativa obrigatória
leaktrace.allowlist[0].location-pattern=com.acme.audit.*
leaktrace.allowlist[0].reason=trilha de auditoria exige o documento

# Desliga a entrega ao agente
leaktrace.enabled=true
```

| Propriedade | Padrão | Descrição |
|-------------|--------|-----------|
| `leaktrace.enabled` | `true` | entrega a configuração ao agente |
| `leaktrace.alert-only` | `false` | só reporta |
| `leaktrace.minimum-severity` | `LOW` | descarta eventos abaixo |
| `leaktrace.rules[n].id/enabled/severity/action` | | ajuste por regra (`br.cpf`, `br.cnpj`, `card.pan`) |
| `leaktrace.allowlist[n].rule-id/location-pattern/reason` | | exceção conhecida |

O IDE autocompleta (metadata gerado pelo `spring-boot-configuration-processor`).

## Regras

- Argumento passado explicitamente no `-javaagent` (`alertOnly`, `minSeverity`) vence a propriedade.
- Eventos antes do contexto subir usam a configuração dos argumentos.
- Configuração inválida (regra duplicada, allowlist sem `reason`) falha a subida do contexto.
- Agente e starter devem ser da mesma versão; se a entrega falhar, sai um aviso no log e a app segue.
