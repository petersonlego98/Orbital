# Orbital v1.4.8 — Android (build de desenvolvimento local; sem release publicada)

Build de desenvolvimento local: `versionName` **1.4.8**, `versionCode` **148**
em `android/build.gradle`. Mantém `minSdk 24` (Android 7.0), `targetSdk 36` e
todos os ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`).

> **Esta não é uma release publicada.** A última versão Android publicada
> continua a **v1.4.5 / versionCode 145** e o instalador Windows publicado
> continua a **v1.1.0**. Nenhuma tag, AAB de publicação ou entrada no Google
> Play existe para a 1.4.8; as notas abaixo registram a árvore de trabalho para
> revisão antes de uma futura publicação.

## Build e artefatos

- APK de depuração local: `android/build/outputs/apk/debug/android-debug.apk`
  (instala como `com.orbital.peterson.debug`; verificar o pacote pelo
  `dumpsys window`, pois o release antigo não é substituído por ele).
- Não há AAB/APK 1.4.8 assinado em `deploy/android/`; o último artefato assinado
  registrado é da 1.4.5.
- Resolução de dependências verificada por configuração: `:server`, `:desktop`,
  `:android:debugRuntimeClasspath`, `:tests:testRuntimeClasspath`, `:tools`,
  `:core` (compile e kapt) e `:annotations` resolvem sem erro. O Arc continua
  vindo do JitPack no hash `7445105cd2`; não há clone local `../Arc`.

## Conteúdo

### 1. Mineração e recursos finitos

- **Reserva finita por depósito** (`core/src/orbital/engine/world/OreReserves.java`):
  o saldo vive em `Tile.extraData` e é salvo com o mapa; quando zera, o overlay de
  minério é removido. Em rede, clientes não descontam a reserva — a simulação
  autoritativa o faz.
- **Raridade dos minérios** (`core/src/orbital/type/ItemRarity.java`): comum
  (dureza ≤ 2, 400 unidades por tile), rara (dureza 3–4, 200) e lendária
  (dureza ≥ 5, 100). A raridade também define agrupamentos na vitrine e o limiar
  de ruído/ chance dos depósitos espalhados.
- **Novos minérios visíveis** (`content/Items.java`, `content/Blocks.java`):
  `fissile-matter` e `dormant-cyst` saem de `hidden` e ganham dureza 5; os
  blocos `ore-fissile-matter` e `ore-dormant-cyst` são gerados no terreno. O
  minério universal `petrônio` (dureza 6) continua substituindo os curingas.
- **Perfuratriz com saldo ao vivo** (`world/blocks/production/Drill.java`): nova
  barra `bar.orereserve` com o restante do minério dominante, contador desenhado
  ao selecionar a perfuratriz, e troca automática de alvo quando o depósito
  acaba.
- **Mineração por unidade e módulo perfuratriz** (`entities/comp/MinerComp.java`,
  `entities/abilities/MiningModuleAbility.java`): a perfuratriz montada mina a
  área real do bloco (contagem de tiles como no `DrillBuild`), soma velocidade e
  estende alcance; durante o corte emite a poeira e o som ambiente do próprio
  bloco.
- **Comando de mina universal** (`type/UnitType.java`): toda casca controlável
  passa a ter `UnitCommand.mineCommand`; o restante do depósito sob o feixe é
  desenhado no tile. Módulos perfuratriz, projetores e defensores de escudo
  passam a animar sobre o casco como o bloco real (rotor, calor, poeira, brilho
  de escudo sob estresse).
- **Ordem de mineração por alvo** (`ui/dialogs/MiningOrderDialog.java`):
  diálogo compartilhado entre o tablet de comando (x86/desktop) e a faixa
  compacta do Android; lista os minérios que a unidade selecionada pode minerar
  via `ItemUnitStance`, ou a opção "todos os minerais".

### 2. Progressão: módulos, níveis e fábrica aérea

- **Filtro de pesquisa T1–T5 no catálogo de módulos** (`game/ModuleTiers.java`):
  tabela explícita de tier para os blocos-módulo; definições desconhecidas caem
  em T1 e continuam visíveis. `ui/dialogs/TurretLoadoutDialog.java` ganha a
  linha All / T1 / T5, independente do filtro de categoria (armas, suporte,
  perfuratriz). `unit-repair-tower` entra explicitamente em T4; módulos sem
  entrada na tabela caem em T1 e continuam visíveis.
- **Aviso de melhorias pagáveis no HUD** (`game/UpgradeAvailability.java`,
  `ui/fragments/HudFragment.java`): no topo central, lista prédios evoluíveis e
  módulos que o núcleo consegue pagar agora; até duas opções com ícone e nome,
  acima disso mostra o contador por tipo (`upgrade.available.modules/buildings/total`).
- **Fábrica aérea que cresce de nível** (`content/Blocks.java`,
  `world/blocks/units/UnitFactory.java`): `airFactoryL3`, `airFactoryL4` e
  `airFactoryL5` são variantes ocultas de 5×5, 7×7 e 9×9; `levelBlocks` troca o
  prédio físico com `growInto`, exige espaço livre ao redor e conserva
  itens, líquidos, payload, plano atual, comando, progresso e a proporção de
  saúde.
- **Menu de construção enxuto** (`Blocks.hideNonAirUnitBlocks()`): apenas a linha
  da fábrica aérea permanece visível no menu; demais fábricas, reconstruidores e
  blocos de unidade ficam `hidden` mas mantêm definição, receitas e sprites para
  saves, mapas e árvore tecnológica.
- **Evolução de prédios** (`ui/dialogs/BuildingEvolutionDialog.java`): revisão da
  interface de níveis e custos; `game/ModuleLevels.java` expõe
  `affordability(cost, have)` para reutilizar a checagem de custo em qualquer
  inventário.

### 3. Interface e controles

- **Preferência de layout da interface** (`core/UiLayoutPreference.java`):
  `uilayout = auto | arm | x86`, aplicado em `Vars.loadSettings()` antes de
  `Vars.mobile` ser resolvido. `auto` segue a detecção do launcher por ABI;
  `arm` força a interface de toque/retrato; `x86` força a interface desktop.
  A troca exige reinício e fica em Configurações → Gráficos.
- **Escala DPI automática mandatória** (`Vars.java`): o slider manual antigo não
  prevalece; a escala sempre vem do provedor DPI da tela, com fallback apenas
  quando não há provider (testes headless).
- **Correções de legibilidade em menu (12/05, validadas no device)**: fundo
  opaco dos submenus de Configurações e dos diálogos (`SettingsMenuDialog`,
  `BaseDialog`), quebra de rótulos longos nos checks, largura responsiva de
  `AboutDialog`, e botões de `PlanetDialog` reorganizados em portrait. Detalhes
  em `CONTROLES_JOGADOR_E_MODULOS.md` (3.12/3.13) e `LAYOUT_VERTICAL_MENUS.md`.
- **Rota com até 15 paradas no modo Novidades** (`input/TestFeaturesMoveControl.java`):
  planejamento antes do despacho, curso travado depois, ordem de mineração
  cancela a rota; vale no toque e no mouse (`MobileInput`/`DesktopInput`).
- **Setores pelo Mapa Estelar**: câmera e seleção de unidade ajustadas
  (`MobileInput`, `UnitCommandTablet`, `HudFragment`); o planeta recentraliza o
  setor do jogador até um arrasto manual.

### 4. Combate e online

- **Habilidades de suporte reavaliadas** (`entities/abilities/`):
  `RepairBeamAbility`, `RepairFieldAbility`, `PointDefenseAbility`,
  `MassDriverAbility`, `TractorAbility`, `ForceFieldAbility`,
  `LiquidSupportAbility`, `StatusFieldAbility` e `MiningModuleAbility`;
  `entities/units/SupportMount.java` guarda os estados visuais usados por esses
  módulos no casco.
- **Battle Royale dimensionado por participantes** (`game/BattleRoyaleMode.java`):
  o bolso de cada jogador mantém 128×256 tiles; o setor nasce com
  `mapWidth()/mapHeight()` (1 jogador → 128×256; 2 → 256×256; 4 → 256×512;
  8 → 512×512), em vez de fixar 512×512 para qualquer quantidade. O log de
  início informa o tamanho e o número de bolsos. Detalhes em
  `SERVIDOR_BATTLE_ROYALE.md`.
- **Setores de esquadrão e identidade online** (`net/online/SquadSectorRegistry.java`,
  `SquadSectorGenerator.java`, `net/EosIdentityBridge.java`): abertura de setor
  por grupo; a ponte EOS segue opcional — sem o AAR local ela compila como
  no-op e o multiplayer usa o caminho TCP/LAN.

## Verificação e pendências

1. **[VALIDADO] `:tests:test` verde.** Suíte local: **908 testes, 0 falhas,
   0 erros, 6 pulados**. Foram corrigidas as 10 falhas de revisão inicial:
   guarda `control != null` nos sons de `TractorAbility`, `RepairBeamAbility`,
   `MiningModuleAbility` e `RepairFieldAbility` (headless não tem `Control`);
   `unit-repair-tower` marcado `moduleOnly` para permanecer no catálogo de
   suporte ao mesmo tempo que sai do menu de construção; tier T4 explícito na
   tabela `ModuleTiers`; e assertiva obsoleta do DPI automático obrigatório
   substituída pela checagem de que o diálogo não registra toggle manual.
   O `:android:assembleDebug` também foi compilado para validação da árvore.
2. **[PENDÊNCIA] Assinar a release.** `keystore.properties` não existe localmente;
   sem ele o APK/AAB de release sai sem assinatura. O workflow
   `.github/workflows/release-aab.yml` injeta os secrets do GitHub; a publicação
   no Play depende da keystore e do SHA-1 da *app signing key*.
3. **[PENDÊNCIA] Publicação.** Nenhum tag ou release foi criado para 1.4.8; este
   arquivo documenta apenas o estado local. O Windows segue na v1.1.0 publicada.
4. **Serviços externos.** No `local.properties` local, Cloudflare, Supabase e EOS
   estão ligados por flag; o padrão dos releases publicados é desligado, e os
   valores sensíveis permanecem fora do versionamento.

> ⚠️ Build em desenvolvimento: ainda pode conter bugs. Reporte em
> <https://github.com/petersonlego98/Orbital/issues>
