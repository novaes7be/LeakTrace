# Release

Publicação no Maven Central (`io.github.novaes7be`) pelo perfil `release` e pelo workflow `.github/workflows/release.yml`.

## Uma vez só (manual, dono do repositório)

1. **Namespace:** entrar no [Central Portal](https://central.sonatype.com) com a conta GitHub `novaes7be`; o namespace `io.github.novaes7be` é verificado automaticamente por login GitHub. Registrar a verificação no PR de release.
2. **Token:** Central Portal → *View Account* → *Generate User Token*. Guardar usuário e senha do token.
3. **Chave GPG:** gerar uma chave só para o projeto e publicar a pública num keyserver:
   ```bash
   gpg --quick-generate-key "LeakTrace release" ed25519 sign 2y
   gpg --keyserver keys.openpgp.org --send-keys <ID_DA_CHAVE>
   gpg --armor --export-secret-keys <ID_DA_CHAVE>   # vai para o secret MAVEN_GPG_KEY
   ```
4. **Secrets** no environment `release` do GitHub (Settings → Environments), de preferência com aprovação obrigatória:

   | Secret | Conteúdo |
   |--------|----------|
   | `CENTRAL_USERNAME` | usuário do token do Central Portal |
   | `CENTRAL_TOKEN` | senha do token |
   | `MAVEN_GPG_KEY` | chave privada armada (ASCII) |
   | `MAVEN_GPG_PASSPHRASE` | senha da chave |

Nenhum desses valores entra no repositório, em `settings.xml` versionado ou em logs.

## A cada versão

1. Num PR, trocar `0.1.0-SNAPSHOT` por `0.1.0` em todos os `pom.xml` (o `leaktrace-bom` não herda do parent: conferir os dois) e atualizar as notas de release.
2. Depois do merge, criar e empurrar a tag:
   ```bash
   git tag -a v0.1.0 -m "LeakTrace 0.1.0"
   git push origin v0.1.0
   ```
3. O workflow confere tag e versões, assina e envia o bundle. A publicação **não** é automática: revisar o deployment no Central Portal (*Deployments*) e clicar em *Publish*.
4. Criar o GitHub Release da tag com as notas e anexar `leaktrace-agent-0.1.0.jar`.
5. Num PR, voltar para `0.1.1-SNAPSHOT`.

## O que é publicado

Parent, `leaktrace-bom`, `annotations`, `core` (com `test-fixtures`), `taint-engine`, `rules`, `sinks`, `reporter`, `agent` (com o classifier `bootstrap`), `processor` e `spring-boot-starter`, cada um com `sources`, `javadoc` e assinatura. Ficam de fora: `demo-app`, `integration-tests`, `benchmarks` e `leaktrace-action` (distribuída pelo GitHub).

## Dry-run local

Sem chave e sem enviar nada: gera `sources` e `javadoc` de todos os módulos publicáveis e passa pelo plugin do Central com envio desligado.

```bash
./mvnw -Prelease -Dgpg.skip -Dcentral.skipPublishing=true -DskipTests clean deploy -s <settings com um server "central" fictício>
```

Com `0.1.0-SNAPSHOT` o plugin só registra que pularia o envio de snapshot; para exercitar o caminho de release, rode numa cópia com a versão trocada para `0.1.0`.
