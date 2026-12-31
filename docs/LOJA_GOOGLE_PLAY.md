# Página do Orbital na Google Play

> Em PowerShell, defina `$env:ORBITAL_ADB_DEVICE` com o endereço e a porta do aparelho de teste.

Material da página da loja atualizado em 17/12/2026 para a versão 2.0.1
(versionCode 201). O **nome e o ícone do app não mudaram**.

## Onde está o material

As mídias são grandes e ficam fora do git, em `reports/play_store_2026-12-17/`
(pasta ignorada):

| Item | Caminho | Formato |
|---|---|---|
| Trailer horizontal | `video/orbital_trailer_16x9.mp4` | 1920x1080, 30 fps, 39 s, com música |
| Trailer vertical (Shorts) | `video/orbital_trailer_9x16.mp4` | 1080x1920, 39 s |
| Screenshots de celular | `final/phone_screenshots/` (PT) e `final/phone_screenshots_en/` (EN) | 8 PNG 1920x1080 |
| Screenshots de tablet | `final/tablet_screenshots/` e `final/tablet_screenshots_en/` | 8 PNG 2560x1440 |
| Imagem de destaque | `final/feature_graphic.png` e `final/feature_graphic_en.png` | 1024x500, RGB sem alfa |
| Capturas brutas | `screenshots_raw/` e `video_raw/` | 1600x900 (BlueStacks) |
| Textos | `DESCRICAO_PLAY_STORE.md` (cópia abaixo) | — |

A Play só aceita vídeo por link do YouTube. O trailer 16:9 está em
https://www.youtube.com/watch?v=z3dBfB8PyFU e foi colocado no campo "Vídeo" da
página padrão (pt-BR; o en-US herda o mesmo link) em 17/12/2026.

### Ordem das screenshots

1. Batalhas épicas em 3D — batalha do Portal com surto solar
2. Encare um buraco negro — Gargântua na Prévia do universo
3. Decole rumo às estrelas — decolagem do módulo de pouso
4. Explore mundos únicos — Aureon, Vulkar e Nexus
5. Voe entre anéis planetários — passagem pelos anéis de Íris
6. Sobreviva às hordas inimigas — explosão na batalha 3D
7. Mais de 60 naves — seleção de nave da Batalha Real (62 naves)
8. Assuma o comando da órbita — pouso em Íris, com o logo

### Roteiro do trailer

Buraco negro (gancho) → explosão na batalha 3D → decolagem, viagem e pouso em
Íris → batalha 3D → planetas → Batalha Real → nave passando pelo Gargântua →
tela final "BAIXE AGORA". Música: `core/assets/music/boss1.ogg`, faixa própria
gerada com Lyria 3 (veja `docs/LYRIA_ALL_MUSIC_PROMPTS.md`, prompt 18).

## Como capturar de novo

- Aparelho: BlueStacks em `$env:ORBITAL_ADB_DEVICE` (1600x900, layout x86), pacote
  `com.orbital.peterson.debug`. Veja `docs/ARTEFATOS_ANDROID.md`.
- Antes de jogar no build de debug, faça backup de
  `/sdcard/Android/data/com.orbital.peterson.debug/files` e confirme que o build
  tem a trava `progressSync` (`PlayGamesService`), para não sobrescrever o save
  na nuvem da campanha real.
- Desligue **Configurações → Gráficos → Mostrar FPS e Ping** durante as capturas
  e religue no fim.
- Boas cenas: **Prévia do universo** (menu principal, botões Decolagem, Órbita
  e Pouso; Gargântua é o destino nº 3, Nexus o nº 100), **Portal** no mapa
  estelar (batalha 3D) e **Batalha Real** contra bots.
- Captura: `adb exec-out screencap -p` e
  `adb shell screenrecord --bit-rate 16000000 --time-limit 45` (no Git Bash use
  `MSYS_NO_PATHCONV=1` antes de caminhos `/sdcard`).

## Textos da loja (cópia de `DESCRICAO_PLAY_STORE.md`)


### 1. Português (Brasil) — pt-BR

#### Descrição curta (71/80 caracteres)

```
Construa colônias, equipe naves com módulos e lute no espaço em 2D e 3D
```

#### Descrição completa (3205/4000 caracteres)

```
Assuma o comando da órbita. Construa uma colônia industrial, monte sua nave peça por peça e defenda o sistema solar em batalhas no mapa e no espaço profundo em 3D.

Orbital é um jogo de estratégia, automação e combate espacial. Você começa com uma única nave em Quatia, extrai minérios, organiza esteiras e fábricas e transforma um pouso modesto em uma rede de colônias espalhadas por planetas, luas e campos de asteroides.

🪐 EXPLORE O SISTEMA SOLAR
• Comece em Quatia e libere novos destinos ao evoluir a Plataforma de Lançamento Avançada: Krios, a lua Lúmen e o buraco negro Gargântua.
• Parta em expedições cronometradas ao campo de asteroides de Gier: o relógio continua correndo mesmo com o jogo fechado.
• Envie recursos entre setores e acompanhe produção, importação e exportação de cada colônia.

🏭 CONSTRUA E AUTOMATIZE
• Perfuratrizes, esteiras, fábricas e defesas para montar sua linha de produção.
• Depósitos de minério com reserva finita e raridade: comuns, raros e lendários.
• Rotas de transporte automáticas que desviam de obstáculos e avisam quando não há caminho.
• Fábrica aérea que cresce de nível e muda de tamanho conforme evolui.
• Inventário global que conecta o que você minera em expedições ao progresso das colônias.

🚀 MONTE SUA NAVE
• Encaixe torres, módulos de mineração, reparo, campo de força e placas de blindagem nas costas das naves aéreas.
• Módulos de T1 a T5, com espaço e orçamento limitados: cada combinação muda seu estilo de jogo.
• Modo Novidades: um laboratório livre para testar qualquer nave e qualquer peça contra ondas inimigas, sem afetar sua campanha.

☄️ BATALHA NO ESPAÇO EM 3D
• Um cometa elétrico ameaça Quatia: alerta vermelho, sirene e uma viagem até o Portal.
• Pilote o Oct em um campo de batalha 3D contra cinco hordas, use asteroides como cobertura, sobreviva a surtos solares, reabasteça na lua de gelo e conserte o casco com o artefato.
• Gráficos com sombras, luzes dinâmicas, explosões com destroços, som posicional e trilha própria, com opção de qualidade leve para aparelhos mais simples.

⚔️ BATALHA REAL
• De 1 a 8 jogadores, cada um com uma única nave em sua própria região.
• Os módulos ficam espalhados pelo setor: recolha, equipe e seja o último sobrevivente.
• Enfrente bots em partidas rápidas, com até 8 participantes.

⏳ PROGRESSO MESMO LONGE DO JOGO
• Seus setores continuam produzindo enquanto você está fora, e as melhorias de módulos terminam no tempo certo.
• Notificação no Android quando uma melhoria fica pronta.

☁️ GOOGLE PLAY GAMES
• Conquistas e salvamento na nuvem da campanha, do inventário e dos desbloqueios.

📱 FEITO PARA O SEU APARELHO
• Interface em retrato para toque e modo horizontal na batalha 3D e na Batalha Real.
• Em Chromebooks e aparelhos x86, layout de computador com mouse e teclado.
• Desempenho otimizado para batalhas com milhares de unidades na tela.
• Interface em português e inglês.

Sem anúncios e sem compras no aplicativo. Orbital é um projeto independente e de código aberto (GPLv3), em desenvolvimento ativo: novos planetas, módulos e modos chegam a cada atualização.

Baixe agora, construa sua primeira colônia e assuma o comando da órbita!
```

### 2. English — en-US

#### Short description (75/80 characters)

```
Build colonies, arm your ships with modules and fight in space in 2D and 3D
```

#### Full description (2988/4000 characters)

```
Take command of the orbit. Build an industrial colony, assemble your ship piece by piece and defend the solar system in battles on the map and in 3D deep space.

Orbital is a strategy, automation and space combat game. You start with a single ship on Quatia, mine ore, lay out conveyors and factories, and grow a modest landing into a network of colonies across planets, moons and asteroid fields.

🪐 EXPLORE THE SOLAR SYSTEM
• Start on Quatia and unlock new destinations by upgrading the Advanced Launch Pad: Krios, the moon Lumen and the Gargantua black hole.
• Launch timed expeditions to the Gier asteroid field: the clock keeps ticking even when the game is closed.
• Ship resources between sectors and track each colony's production, imports and exports.

🏭 BUILD AND AUTOMATE
• Drills, conveyors, factories and defenses to build your production line.
• Ore deposits with finite reserves and rarity: common, rare and legendary.
• Automatic transport routes that steer around obstacles and warn you when there is no path.
• An air factory that levels up and grows in size as it evolves.
• A global inventory that links what you mine on expeditions to your colonies' progress.

🚀 BUILD YOUR SHIP
• Mount turrets, mining, repair and force field modules and armor plates on the back of your air units.
• Modules from T1 to T5, with limited slots and budget: every combination changes how you play.
• Novidades mode: a free sandbox to test any ship and any part against enemy waves, without touching your campaign.

☄️ 3D SPACE BATTLE
• An electric comet threatens Quatia: red alert, sirens and a journey to the Portal.
• Fly the Oct on a 3D battlefield against five hordes, take cover behind asteroids, survive solar storms, refuel at the ice moon and let the artifact repair your hull.
• Shadows, dynamic lights, explosions with debris, positional sound and an original soundtrack, plus a light quality option for simpler devices.

⚔️ BATTLE ROYALE
• 1 to 8 players, each with a single ship in their own region.
• Modules are scattered across the sector: grab them, equip them and be the last one standing.
• Take on bots in quick matches with up to 8 participants.

⏳ PROGRESS WHILE YOU'RE AWAY
• Your sectors keep producing while you're away, and module upgrades finish on time.
• Android notification when an upgrade is ready.

☁️ GOOGLE PLAY GAMES
• Achievements and cloud save for your campaign, inventory and unlocks.

📱 MADE FOR YOUR DEVICE
• Portrait touch interface, with landscape mode in the 3D battle and Battle Royale.
• On Chromebooks and x86 devices, a desktop layout with mouse and keyboard.
• Optimized for battles with thousands of units on screen.
• Interface in English and Portuguese.

No ads and no in-app purchases. Orbital is an independent, open-source project (GPLv3) in active development: new planets, modules and modes arrive with every update.

Download now, build your first colony and take command of the orbit!
```

### 3. Novidades desta versão (2.0.1)

#### pt-BR (337/500 caracteres)

```
• Cometa elétrico em Quatia leva a uma batalha espacial em 3D pelo Portal, com gráficos, efeitos e som novos
• Plataforma de Lançamento Avançada libera Krios, Lúmen e Gargântua
• Rotas de transporte automáticas que desviam de obstáculos
• Batalhas grandes muito mais fluidas
• Novo menu animado, tela de boas-vindas e sprites de minérios
```

#### en-US (315/500 characters)

```
• An electric comet over Quatia leads to a 3D space battle through the Portal, with new graphics, effects and sound
• The Advanced Launch Pad unlocks Krios, Lumen and Gargantua
• Automatic transport routes that steer around obstacles
• Much smoother large battles
• New animated menu, welcome screen and ore sprites
```

### 4. Categoria, tags e classificação

- **Tipo de app:** Jogo
- **Categoria sugerida:** Estratégia (alternativa: Simulação)
- **Tags sugeridas (até 5, da lista de tags de jogos da Play):** Estratégia · Construção de base · Ficção científica · Multijogador · Batalha real
  - Se alguma não aparecer exatamente assim no Console, use a mais próxima (ex.: "Espaço", "Gerenciamento de recursos", "Offline").
- **Classificação indicativa (questionário IARC):**
  - Violência: combate entre naves e robôs, sem sangue nem humanos realistas — tende a Livre / 10+ (PEGI 7, ESRB E10+).
  - Interação entre usuários: **não** na página atual: a descrição não cita chat, amigos nem salas online, porque o build de release (CI) sai sem as flags `orbital.service.*`. Se esses recursos forem ligados no release, volte a citá-los e responda "Sim".
  - Sem compras no app, sem anúncios, sem jogos de azar, sem compartilhamento de localização.
- **Anúncios:** marcar "Não contém anúncios" (nenhum SDK de anúncios ou faturamento no `android/`).

### 5. Base das afirmações e o que ficou de fora

**Fontes usadas**
- `git log` (commits f48f68aa9e cometa elétrico/3D/modo horizontal; b1bce56156 plataforma avançada e rotas; 0d5eb31051 e 38252c68a1 portal 3D; fa67e9e29f e 6175ab7b2a desempenho; fb364cc830 e 438a714af2 menu e boas-vindas; e44829fa9a sprites de minérios; 58c889c3b2 cloud save, chat de amigos; da319759b7 versão 2.0.1).
- `core/assets/bundles/bundle_pt_BR.properties` e `bundle.properties` (nomes: Quatia, Krios, Lúmen/Lumen, Gargântua/Gargantua, Gier, Portal, Oct, Novidades, Batalha Real, Plataforma de Lançamento Avançada, amigos/chat, salas EOS por código).
- `core/src/orbital/content/Planets.java` (Lúmen é lua de Quatia; Gargântua é buraco negro; Gier é o campo de asteroides).
- `README.md`, `docs/VISAO_DE_JOGO_ORBITAL.md`, `docs/RELEASE_NOTES_v1.4.8.md` (reservas finitas/raridade, T1–T5, fábrica aérea evolutiva, layout x86).
- `docs/SERVIDOR_BATTLE_ROYALE.md` (1 a 8 jogadores, bots ou sala online).
- `docs/PROGRESSAO_OFFLINE.md`, `docs/EXPANSAO_DO_UNIVERSO.md` (produção offline, relógio da expedição).
- `docs/PLAY_GAMES_CLOUD_SAVE.md`, `android/src/orbital/android/PlayGamesService.java` (conquistas, cloud save), `AndroidLauncher.java` (notificação de melhoria concluída).
- `android/build.gradle` (versão 2.0.1/201; nenhuma dependência de anúncios ou Play Billing).

**Deixado de fora ou a conferir**
- **Idiomas:** existem ~34 arquivos `bundle_*.properties`, mas os herdados não têm os textos novos (ex.: `bundle_es` e `bundle_pt_PT` não têm nenhuma chave `portal.`). Por isso a descrição promete só português e inglês.
- **Online:** as salas da Batalha Real e o chat dependem dos serviços EOS/Cloudflare/Supabase, que só entram no build com as flags `orbital.service.*`. O workflow `release-aab.yml` não as liga e a Segurança dos dados declara que o app não coleta dados, por isso a descrição de 17/12/2026 não menciona salas online, lista de amigos nem chat. Ao ligar esses serviços no release, atualize a descrição e a Segurança dos dados juntas.
- **Ordem de liberação dos planetas:** as fontes divergem (o bundle diz Krios e Gier ao construir, Lúmen no nível 2 e Gargântua no nível 3; o commit cita Gier no nível 2). O texto só lista os destinos, sem os níveis.
- **Crédito ao Mindustry:** não está na descrição porque a regra da Play desaconselha citar outros jogos; o crédito GPLv3 aparece dentro do jogo (`menu.attribution.*`). Se quiser, acrescente no fim: "Projeto independente derivado de código aberto GPLv3; código-fonte disponível no GitHub."
- Não foram mencionados: Windows/PC, editor de mapas, mods, multiplayer LAN, Serpulo/Erekir (campanhas desativadas) nem os números exatos de FPS dos testes.
