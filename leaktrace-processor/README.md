# leaktrace-processor

- Responsabilidade: annotation processor que valida `@Sensitive`/`@Ignore` em tempo de build.
- Dono: B
- API pública: `LeakTraceProcessor`, registrado em `META-INF/services/javax.annotation.processing.Processor`.
- Depende de: nada em runtime (lê anotações por nome); testes usam `leaktrace-annotations`.

## Diagnósticos

| Tipo | Quando |
|------|--------|
| Erro | `@Sensitive` em tipo que não é texto (`CharSequence`, `char[]`, `byte[]`) ou em método `void`. O agente só marca texto. |
| Aviso | `@Sensitive` e `@Ignore` no mesmo elemento (o `@Ignore` vence). |
| Aviso | `@Sensitive` em campo de classe comum: o agente marca parâmetros, retornos e componentes de record, não leitura de campo. |
| Aviso | `toString()` declarado expõe o campo sensível. |

Heurística do `toString`: avisa quando o corpo cita o nome do campo (`cpf`, `this.cpf`), o accessor (`cpf()`) ou o getter (`getCpf()`). Não segue chamadas a outros métodos, não vê código gerado (Lombok) e não avisa sobre o `toString` implícito de record, que o agente cobre pela busca por conteúdo. Fora do javac (ex.: ECJ) esse aviso é omitido.

Num record, o javac copia a anotação do componente para campo, parâmetro e accessor; o diagnóstico sai uma vez, no componente.

## Uso (Maven)

```xml
<dependency>
    <groupId>io.github.novaes7be</groupId>
    <artifactId>leaktrace-processor</artifactId>
    <version>${leaktrace.version}</version>
    <scope>provided</scope>
</dependency>
```

No JDK 23+ o javac não roda processors do classpath sem pedir: nomeie-o em `maven-compiler-plugin` (`<annotationProcessors>`) ou use `annotationProcessorPaths`. Exemplo em `demo-app/pom.xml`.
