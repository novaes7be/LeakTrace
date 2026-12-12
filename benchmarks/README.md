# benchmarks

- Responsabilidade: medir o overhead do LeakTrace (JMH e carga no demo-app, com e sem agente).
- Dono: A
- API pública: nenhuma (não publicado, não roda no CI).
- Depende de: sinks, rules, taint-engine, core (fakes), e dos jars do agente e do demo como arquivos (módulo de montagem).

```bash
./mvnw -q -pl benchmarks -am package -DskipTests
java -jar benchmarks/target/benchmarks.jar [jmh|load|all]
```

`-Dbench.quick=true` encurta tudo (só para validar o harness). Resultados e método: [docs/PERFORMANCE.md](../docs/PERFORMANCE.md).
