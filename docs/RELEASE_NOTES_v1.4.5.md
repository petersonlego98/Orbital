# Orbital v1.4.5 — Android (versão de publicação)

Release **v1.4.5** — `versionName` **1.4.5**, `versionCode` **145** em `android/build.gradle`.
 Mantém `minSdk 24` (Android 7.0), `targetSdk 36` e todos os ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`). A release Windows publicada continua sendo a **v1.1.0**; estas notas cobrem o Android.

## Build

- **AAB para publicação:** `deploy/android/Orbital-1.4.5-unsigned.aab`

O AAB é gerado **sem assinatura**, para ser assinado com a keystore de release antes do upload, como nas versões anteriores. O `mapping-1.4.5.txt` correspondente está em `deploy/android/`.

- SHA-256: `868c2c340a5f180341220375458cca72cf010e493b40dc9e76fe345a3372415a`
- Tamanho: 117.944.224 bytes; `sha256sum -c Orbital-1.4.5-unsigned.aab.sha256` OK.
- Verificado no AAB: manifest com `versionCode=145` e `versionName=1.4.5`; DEX com `ServiceFlags`,
  `NovidadesSave`, `PlayGamesCloudSave`, snapshot `orbital-novidades` e a mensagem
  `novidades.session.restored`; libs `libEOSSDK.so` e `liborbital_eos.so` presentes; nenhuma URL ou
  ID dos serviços externos no DEX ou nos recursos; pacote **sem assinatura**.
- Os artefatos 1.4.4 foram movidos para `deploy/android/_archive/`; o diretório ativo contém só a 1.4.5.

## Conteúdo

- **Seletor de layout por ABI no APK:** na inicialização, o Android lê `Build.SUPPORTED_ABIS` e define a interface antes de carregar o jogo. Em ARM, permanece o layout touch/retrato, com escala automática por DPI; em x86/x64, o APK ativa o layout desktop já existente em `core/`: paisagem, mouse/teclado e escala de interface 100% (sem o provedor de DPI móvel). A orientação não fica mais travada no manifesto — o padrão segue o layout ativo. O pacote é único para todos os ABIs; não há build Windows embutido.
- **Battle Royale de 1 a 8 jogadores:** o diálogo de pré-partida (`BattleRoyalePreSetupDialog`) escolhe quantos participantes entram (cada número é um jogador, não uma equipe), com bots preenchendo as vagas vazias, ou cria/entra em um lobby para jogadores reais. O mapa sem núcleos é dividido conforme a quantidade escolhida e vence a última esquadra viva. O host é autoritativo sobre o loot: ele gera os módulos no chão, aplica coletas e quedas e envia snapshots aos clientes, que nunca criam ou removem loot por conta própria.
- **Lobbies EOS/P2P com Play Games (desativado por padrão; veja a seção abaixo):** o lobby é criado no diálogo de pré-partida já dimensionado com a quantidade de jogadores; quem entra lê o PUID do host e conecta em `eos:<puid>`. O `authCode` do Play Games é trocado por um `idToken` da Google via `POST /token` de um Cloudflare Worker e usado no login do EOS Connect. O SDK EOS é opcional e não é versionado; sem o AAR, a ponte JNI compila como no-op e o jogo segue no caminho normal de multiplayer. `CloudSyncService` cuida da sincronização de estado do jogador (`/bootstrap` e `/sync`), com configuração remota e failover.
- **Save do modo Novidades preparado para atualizações:** o arquivo de configuração passou a carregar um marcador de versão (`version`), com migração do formato antigo para o novo — um save de uma versão anterior é atualizado, não descartado. Uma configuração escrita por uma build **posterior** é recusada (fica em `session.json.rejected`) e nunca é enviada à nuvem, para não quebrar o outro aparelho. Cada gravação guarda a anterior em `session.json.bak`, e um arquivo principal truncado cai no backup. Bloco que sumiu do jogo invalida só o próprio campo. O save de campanha já tinha essa proteção (13 versões de formato, conteúdo gravado pelo nome, tabela de renomeação e backup automático), e a diferença está documentada em `docs/PLAY_GAMES_CLOUD_SAVE.md`.
- **Saved Games do Play Games: só a configuração do modo Novidades.** O snapshot `orbital-novidades` carrega um JSON com a sessão de Novidades (casco, módulos dorsais, torres, suportes, tinta, fase das ondas e time inimigo), gravado fora do diretório de saves. **Os saves de campanha não são mais enviados para a nuvem** — continuam só no aparelho, como antes. A sincronização roda uma vez por processo, na primeira autenticação bem-sucedida, e vale o mais recente dos dois lados: nuvem mais nova substitui o arquivo local, arquivo local mais novo é enviado. Sair do modo Novidades para o menu ou iniciar as ondas salva a sessão e dispara o upload. O conteúdo é validado como JSON antes de substituir o arquivo local, e uma configuração que chega durante uma sessão ativa não remonta o casco sob o jogador.
- **Módulos dorsais:** armas montadas em unidades aéreas usam cópias de balas *air-capable* (inclusive balas aninhadas), para que o projétil do bloco funcione no casco. A validação dos encaixes considera o grupo real do módulo — uma definição 1x1 de um grupo 2x2 não é aceita em um casco que não comporta o grupo 2x2 — e a checagem de silhueta usa o footprint do bloco, não o tamanho da sprite desenhada. O catálogo de construção e a evolução de prédios/fábricas seguem presentes. O HUD compacto permanece no Android fora da Batalha Real, enquanto o HUD clássico continua no desktop e na Batalha Real, com as duas camadas controladas por visibilidade em tempo de execução.

## Serviços externos desativados por padrão

Cloudflare, Supabase e Epic Online Services ficam **desligados** nesta build. `ServiceFlags`
(`core/src/orbital/service/ServiceFlags.java`) lê três flags do sistema (`orbital.service.cloudflare`,
`orbital.service.supabase`, `orbital.service.eos`), todos com padrão `false`, e o launcher Android
só injeta as configurações quando o flag correspondente está ligado:

- sem Cloudflare/Supabase, `CloudSyncService` fica sem URL nenhuma e `bootstrap()` retorna antes
  de qualquer requisição;
- sem EOS, o SDK proprietário não é carregado, a ponte de identidade fica vazia, nenhum `authCode`
  do Play Games é trocado no Worker e o multiplayer usa o provedor TCP/LAN normal;
- **o Play Games continua ativo** — conquistas e o save do modo Novidades não dependem desses
  três serviços.

As URLs, IDs e o segredo da Epic ficam apenas em `local.properties` (gitignored). Quando todos os
flags estão desligados, nem o APK carrega esses valores: as `resValue` são geradas vazias. Para
reativar, descomente o flag desejado em `local.properties` e recompile. Nenhum dado desses
serviços permanece em arquivo versionado.

> O histórico local foi consolidado em um único commit antes do push: os IDs/URLs que estavam
> versionados em commits antigos **não foram publicados** e não aparecem no commit atual. Os
> valores ficam apenas em `local.properties` (gitignored).

## Verificação

- `:core:compileJava` e `:android:compileDebugJavaWithJavac`: BUILD SUCCESSFUL.
- Suíte `:tests:test`: **BUILD SUCCESSFUL** — 855 testes, 0 falhas, 13 pulados. Os 13 pulados são
  testes legados de save (`@Disabled("legacy save: content ids changed after removing item
  crafters")`) e verificações de Vulkan sem device na máquina.
- Novo teste `tests/src/test/java/NovidadesSaveTest.java` (8 testes): a configuração fica fora do
  diretório de saves, não é gravada fora do modo, um payload quebrado não substitui configuração
  boa, um formato de build posterior é recusado e guardado à parte, um formato antigo é migrado,
  e um arquivo principal corrompido cai no backup.

## Pendente para publicar (fora do código)

1. Assinar o AAB com a keystore de release e conferir o SHA-1 da *app signing key* em *Play Console → Setup → App integrity* antes de cadastrá-lo no Play Games Services.
2. Publicar as alterações do Play Games e manter a conta de tester no projeto e no track interno.
3. Ativar **Saved Games** em *Play Console → Play Games Services → Configuração* e adicionar as contas de teste: sem isso o snapshot do modo Novidades falha e o jogo segue só com o arquivo local.
4. Confirmar no Epic Developer Portal as políticas de Lobbies/P2P do client e o provedor de identidade Google **somente se** for reativar EOS (`orbital.service.eos=true`).

> ⚠️ Build em desenvolvimento: ainda pode conter bugs. Reporte em
> <https://github.com/petersonlego98/Orbital/issues>
