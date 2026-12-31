# Relatório de desempenho do servidor de eventos — 27/12/2026

**Servidor:** Debian 13, Ethernet, 4 GB de RAM e Java 21 headless.
**Cliente:** emulador Android 9 (BlueStacks, 1600×900), APK debug 2.2.0.
**Data:** 27/12/2026, 22:44–22:53 UTC.

---

## 1. Condição do teste (importante)

- O APK Android **não tem como ativar o modo autoritativo** (`-Dorbital.authoritative=1` é
  system property lida no início do processo; o `AndroidLauncher` não a define). Com o servidor
  oficial autoritativo o cliente conecta e cai em ~20 s com
  *"Tempo esgotado ao receber snapshots UDP"* — o servidor autoritativo não envia snapshots.
- Por isso o teste usou uma instância **temporária em modo legado** (`orbital-perf`,
  `systemd-run`, sem `-Dorbital.authoritative=1`), que é o protocolo que o APK fala. O serviço
  oficial `orbital-events` ficou parado durante o teste e foi restaurado no fim (ativo,
  autoritativo, agenda vazia).
- **Um único jogador** (um emulador), parado na base, sem combate. Mapa `Glacier` (150×250) em
  todos os modos; `host-br` (Battle Royale, 512×512, espera 8 jogadores) com 1 conectado.
- 45 s de amostragem por modo, 1 amostra/s: CPU% do processo Java (1 núcleo = 100%), RSS,
  threads, conexões TCP estabelecidas em 6567, bytes/s da interface `enp2s0` (inclui SSH/ADB) e
  datagramas UDP/s do sistema (`nstat`). `status` do servidor antes e depois (FPS, heap,
  unidades/inimigos, jogadores).

## 2. Resultados

| Modo | Comando | CPU média | CPU pico | RSS | Threads | Conexões | Rx/Tx interface | UDP saída | FPS servidor | Heap | Jogadores |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Sobrevivência | `host Glacier survival` | 1,31% | 4% | 368,9 MB | 29 | 1 | 1,6 / 1,5 KB/s | 10,3 pps | 60 | 155→157 MB | 1 |
| Areia | `host Glacier sandbox` | 1,36% | 5% | 365,5 MB | 29 | 1 | 1,6 / 1,5 KB/s | 10,3 pps | 60 | 194→196 MB | 1 |
| Ataque | `host Glacier attack` | 1,27% | 7% | 367,8 MB | 29 | 1 | 1,6 / 1,5 KB/s | 10,3 pps | 60 | 96→98 MB | 1 |
| PvP | `host Glacier pvp` | 0,73% | 5% | 370,0 MB | 29 | 1 | 1,6 / 1,5 KB/s | 10,3 pps | 60 | 134→135 MB | 1 |
| Batalha Real | `host-br` | 1,96% | 27% | 377,6 MB | 29 | 1 | 1,9 / 2,6 KB/s | 15,4 pps | 60 | 193 MB | 1 (de 8) |
| Sobrevivência + 6 ondas | `host Glacier survival` + `runwave` ×6 | 1,93% | 16% | 377,8 MB | 29 | 1 | 1,6 KB/s (tx) | 10,3 pps | 60 | 232→234 MB | 1 |

Observações:

- O **pico de 27%** na Batalha Real é a geração do mapa 512×512 e a entrada do jogador (uma
  amostra isolada); a média ficou em 1,96%.
- `runwave` levou a wave de 1 para 7, mas `enemies` ficou em **0**: o mapa `Glacier` não gerou
  inimigos — o teste de ondas **não** produziu carga de combate.
- `status` no Battle Royale: `8 units / 1 enemies`, partida aguardando os 8 jogadores.
- UDP de saída ~10 pps (snapshots 5/s + pings); ~15 pps no Battle Royale (8 unidades).
- Heap do servidor oscilou entre 96 e 234 MB conforme o modo; RSS estável em ~365–378 MB
  (JVM com `-Xms256m -Xmx1536m`).
- O servidor headless reporta 60–61 FPS em todos os modos.

## 3. Leitura

Em repouso com 1 jogador o custo é baixo: **menos de 2% de um núcleo**, ~370 MB de RSS e
~1,5–2,6 KB/s de rede, com pico pontual na criação do mapa. Os quatro modos no mesmo mapa têm
custo praticamente igual porque a simulação não tinha entidades ativas além da unidade do
jogador. **Não há, nesta medição, dados de estresse** (8 jogadores reais, ondas com inimigos,
combate, construção em massa) — o número de 1,96% não deve ser lido como teto de capacidade.

## 4. Limitações e próximos passos

1. **Cliente Android x modo autoritativo:** para testar o modo de eventos com o emulador é
   preciso um APK que ative `orbital.authoritative` (ex.: via `BuildConfig`/intent no
   `AndroidLauncher`) ou um cliente desktop com a flag. Hoje o APK 2.2.0 só fala o protocolo
   legado.
2. **Mais jogadores:** um emulador = 1 jogador. O `host-br` só inicia com 8; para estressar é
   preciso um segundo emulador/aparelho ou clientes headless.
3. **Carga real:** usar um mapa com spawns/ondas ativos (o `Glacier` não gerou inimigos) e
   forçar várias ondas/combate.
4. **Rede:** medir o tráfego da interface inclui SSH/ADB; para isolar o jogo, capturar com
   `tcpdump`/`nstat` por porta ou medir no cliente.

## 5. Artefatos

- `deploy/event-server/` — serviço, CLI e netlog usados no servidor.
- `.tools/perf_modes.py` — script de medição (SSH + ADB); resultados brutos em
  `.workbuddy-ai/perf/perf-modes-20261227-195157.json`, `perf-modes-20261227-195328.json` e
  `survival-waves.json`.
- Capturas do emulador em `.workbuddy-ai/shots/` (`adb_conn_legacy.png`, `noplayer-*.png`).

---

## 6. Teste de estresse — máximo de bots e eventos (27/12, 23:05–23:17 UTC)

**Jogadores:** continua **1 jogador real** (um único emulador). O servidor aceita até 30
(`playerlimit` padrão), mas não há segundo cliente neste ambiente; os "bots" foram criados no
próprio servidor pelo console `js` (Rhino): `content.unit("dagger"/"flare").spawn(Team.crux, …)`
com `rules.editor=true`, `unitCap=100000` (sem isso o `add()` mata a unidade por cap) e
`canGameOver=false`/`waves=false`. Mapa `Domain` (494×494) — o único grande que carregou;
`Archipelago`, `Islands`, `Debris_Field`, `Fortress` e os de 256×256 falharam no load.

### A — legado (o protocolo que o APK fala), emulador conectado (1 jogador) + bots parados (IA)

| Bots (total) | CPU média | CPU pico | RSS | UDP saída | Tx interface | FPS servidor |
|---|---|---|---|---|---|---|
| 100 (101) | 10,73% | 41% | 416,2 MB | 72,0 pps | 15,9 KB/s | 60 |
| +300 (401) | 8,87% | 13% | 415,7 MB | 267,4 pps | 59,7 KB/s | 60 |
| +600 (1001) | 22,13% | 23% | 416,5 MB | 653,1 pps | 146,6 KB/s | 61 |
| +1000 (2001) | 50,07% | 62% | 417,9 MB | 1278,0 pps | 287,2 KB/s | 60 |

### B — autoritativo + event log (serviço oficial), bots parados, sem jogador

| Bots | CPU média | CPU pico | RSS | FPS | Heap | Log de eventos |
|---|---|---|---|---|---|---|
| 100 | 5,33% | 28% | 216,9 MB | 60 | 65 MB | 0,01 MB |
| 400 | 11,87% | 48% | 220,5 MB | 61 | 70 MB | 0,02 MB |
| 1000 | 16,93% | 22% | 235,4 MB | 61 | 61 MB | 0,05 MB |
| 2000 | 40,80% | 58% | 268,3 MB | 60 | 78 MB | 0,11 MB |

Bots parados não geram `UNIT_POSITION` (a amostragem só emite quando a posição muda) — por isso
o log de eventos ficou pequeno.

### C — autoritativo + bots em movimento forçado (10 Hz via `js`/`Trigger.update`)

| Bots | CPU média | CPU pico | RSS | FPS servidor | Heap |
|---|---|---|---|---|---|
| 500 | 66,3% | 81% | 487,9 MB | 33 | 295 MB |
| 1000 | 87,2% | 97% | 492,0 MB | 19 | 345 MB |
| 2000 | 103,5% | 106% | 494,3 MB | 10 | 285 MB |

Eventos: o `seq` do `EventStore` foi de 61.079 (antes do teste C) para 244.398 (fim) =
**183.319 eventos em ~1 min de movimento** (média ~3 mil/s; pico medido com 500 bots:
32.052 → 61.079 em 5 s = ~5,8 mil/s). Log de 5,3 MB (~22 bytes/evento). O FPS do servidor caiu
de 60 para 33/19/10 conforme os bots.

**Bug encontrado e corrigido:** no modo autoritativo o `EventReplicator.flush()` lia o
`EventStore` a cada frame enquanto o `BufferedOutputStream` ainda não tinha descarregado →
`EOFException` (`[online] could not read event log: null`) em loop e o log não crescia.
Corrigido em `EventStore.forEachFrom()` (descarrega o buffer antes de ler), recompilado
(`a0d8587e…`), reenviado via `server.jar.new` + hash + `mv` + restart; 0 ocorrências do erro
depois; testes JVM de eventos verdes (37 em 9 suítes). O log de eventos do teste (5,3 MB) foi
apagado e o serviço ficou em menu, agenda vazia.

**Leitura:** com bots parados o custo é baixo; com bots em movimento a 10 Hz o servidor satura
1 núcleo em 2000 bots (103%) e cai para 10 FPS — o teto prático com eventos autoritativos
ficou entre 500 e 1000 bots em movimento (33 e 19 FPS; 66% e 87% de CPU). A extrapolação para
"muitos jogadores" não é possível com 1 cliente; o teste mostra o custo de simulação e de
eventos, não de conexões.

---

## 7. Otimizações de desempenho (27/12, 23:25–23:50 UTC)

**O que foi mudado no código (`core`, jar `207cdd8b…`):**

1. **Replicator sem reler o disco:** `EventReplicator.flush()` chamava `EventStore.forEachFrom`
   a cada frame, varrendo o arquivo inteiro desde o cursor — custo O(tamanho do log) por
   frame. O `EventStore` agora mantém em memória os 65.536 eventos mais recentes (`ArrayDeque`)
   e `forEachFrom` serve o cursor do replicator direto do deque; o disco só é lido em
   reabertura/cursor antigo.
2. **Sem conexão, sem lote:** o `flush()` só avança o cursor quando não há conexão ativa (os
   eventos continuam persistidos); não monta o pacote binário à toa.
3. **Codec sem alocação por evento:** `EventCodec.write` deixou de criar
   `ByteArrayOutputStream` + `DataOutputStream` + `CRC32` por registro; escreve num buffer
   `ThreadLocal` com CRC `ThreadLocal` e faz uma única escrita no stream.
4. **Helpers do `EventRecorder` diretos:** `varint`/`zigzag`/`floatField`/`string` escrevem em
   `byte[]` (antes cada campo alocava dois streams).
5. **`EventRecord.rawPayload()`** evita a cópia defensiva no caminho de escrita.
6. **JVM:** `-Xms512m -Xmx1536m -XX:+UseG1GC -XX:MaxGCPauseMillis=50 -XX:+DisableExplicitGC`.
7. **CPU:** governor `performance` nos dois núcleos, aplicado por
   `/usr/local/bin/orbital-cpu-performance` no `ExecStartPre` do serviço.
8. **Log à prova de registro parcial:** `EventCodec.read` devolve `null` para registro
   truncado; `EventStore.open()` trunca o resto inválido (com aviso no log) e o
   `ServerLauncher` fecha o store num shutdown hook. Antes, um `systemctl stop` no meio do
   flush deixava 1 byte parcial e o serviço subia sem event log
   (`Could not start the event log: null`). Teste novo `EventLogTest.storeRecoversFromTornTail`.
9. **Diagnóstico:** `ServerLauncher` imprime o stack se o event log falhar ao abrir.

**Antes × depois** (cenário C, autoritativo + bots movendo a 10 Hz, 10 s por patamar, mesmo
`Domain`, mesmo hardware 2×Core 2 Duo E7400). "Antes" = jar `a0d8587e`, governor `schedutil`,
flags antigas; "depois" = otimizações + flags + governor `performance`, event log ativo:

| Bots | Antes CPU / FPS | Depois CPU / FPS | Eventos/s (depois) | RSS (depois) |
|---|---|---|---|---|
| 500 | 66,3% / 33 | 9,2% (pico 13) / 60 | 7.110 | 223 MB |
| 1000 | 87,2% / 19 | 14,8% (pico 16) / 60 | 14.107 | 250 MB |
| 2000 | 103,5% / 10 | 35,2% (pico 58) / 60 | 27.972 | 437 MB |
| 4000 | não medido | 78,0% (pico 88) / 60 | 55.521 | 444 MB |

**Leitura:** o gargalo não era a simulação nem o CPU em si: era o custo por frame do
replicator (relendo o log) e as alocações por evento. No mesmo hardware a capacidade subiu
~4–6×: 2000 bots saíram de 10 FPS para 60 FPS; 4000 bots agora rodam a 60 FPS com 78% de um
núcleo. As ressalvas do teste continuam: 1 jogador real, bots via `js`, `editor=true`; não
mede conexões de rede.

**Nota de execução:** o teste com governor/JVM rodado antes da correção do registro parcial
saiu sem event log (`OnlineHolder` nulo por causa do `open()` que falhou) e foi descartado;
os números "depois" acima são com o log ativo e `events_per_s` lido do `seq` do `EventStore`.
O log de teste foi apagado e o serviço ficou em menu, agenda vazia, com o jar `207cdd8b…`.

---

## 8. Runtime em RAM e resultados no SSD (28/12/2026, 00:14–00:16 UTC)

**Objetivo:** o servidor roda inteiro na RAM; o SSD recebe somente os resultados das partidas.

- **RAM (`/run/orbital`, tmpfs 1G, unit `run-orbital.mount`):** `WorkingDirectory` do serviço,
  com `config/` (cópia de `settings.bin`/`rules.hjson` feita no `ExecStartPre` pelo
  `orbital-ram-setup`) e `events/` (log autoritativo em streaming, `EventStore`). O log de
  eventos deixa de ser escrito no SSD a cada registro.
- **SSD (`/opt/orbital`):** `server.jar`, `config/` (agenda `events.json` e `events-state.json`
  lidos via `-Dorbital.events.file`; `settings.bin` sincronizado de volta no `ExecStopPost` pelo
  `orbital-ram-sync`), `logs/net.log` (diagnóstico) e `results/`.
- **Resultados:** novo `ResultArchiver` detecta o início/fim da partida no `update()` do
  `ServerControl`; ao terminar (`stop`, game over ou shutdown) grava em
  `/opt/orbital/results/<AAAAMMDD-HHMMSS>-<mapa>-<modo>/`:
  - `events.log` — somente os eventos daquela partida (`EventStore.writeTo(firstSeq, …)`),
    com header próprio; legível pelo mesmo `EventCodec`;
  - `result.json` — `map`, `mode`, `startedAt`, `endedAt`, `durationSeconds`, `firstSeq`,
    `lastSeq`, `events`, `logFile`, `logBytes`, `reason`.
  Partida sem eventos não gera pasta.
- **Teste real:** `host Domain survival` + 40 bots movendo (3 s) + `stop` →
  `[results] archived 4280 events (87 KB)` em
  `/opt/orbital/results/20261228-001455-Domain-survival/` (`events.log` 89.364 B,
  `result.json`: `events:4280`, `lastSeq:4279`, `durationSeconds:23`, `reason:end`); tmpfs em
  100K; `df -h /run/orbital` = 1% de 1G. Agenda no SSD pelo CLI recarregou sem reiniciar
  (`agenda loaded: 1 valid` → `0 valid`). Artefatos de teste apagados.
- **Testes:** `EventLogTest.storeExportsFromSeq` novo (9 no `EventLogTest`, 39 no pacote de
  eventos/online, 0 falhas). Jar `b7bcbefd…`.

---

## 9. Estimativa de jogadores máximos (28/12/2026)

**Limites medidos no servidor:** 2 núcleos Core 2 Duo E7400 @ 2,8 GHz (simulação single-threaded),
3,9 GB RAM (~3 GB livres), link `enp2s0` **100 Mbps full duplex** (Realtek RTL810xE Fast
Ethernet — a placa não suporta Gigabit), `playerlimit` = **30**.

**Custo medido por unidade ativa** (bot movendo a 10 Hz, cenário C): ~13,9 eventos/s, ~0,4 KB/s
por cliente e ~0,02% de CPU por unidade (4000 bots = 78% de 1 núcleo, 60 FPS; 55.521 ev/s,
~29 B/evento). No modo autoritativo o stream de eventos é **broadcast**: cada cliente recebe
tudo, então a banda total = clientes × taxa de eventos × 29 B.

| Unidades ativas por jogador | Total (30 jogadores) | Banda total | % do link 100 Mbps | CPU (1 núcleo) |
|---|---|---|---|---|
| 1 | 30 | 0,36 MB/s | 3% | <1% |
| 5 | 150 | 1,8 MB/s | 14% | ~3% |
| 10 | 300 | 3,6 MB/s | 29% | ~6% |
| 20 | 600 | 7,2 MB/s | 58% | ~12% |
| 30 | 900 | 10,9 MB/s | 87% | ~18% |
| 50 | 1500 | 18 MB/s | 145% (estoura) | ~29% |

**Conclusão:**

- **30 jogadores** (limite configurado) é viável com até **~20–25 unidades ativas em movimento
  por jogador** (~600–750 unidades no total): ~60–75% do link e ~12–15% da CPU.
- **O gargalo é a rede de 100 Mbps, não a CPU.** O link satura por volta de **900 unidades
  ativas no total** (ex.: 30 jogadores com 30 unidades cada). A CPU aguentaria ~5.000 unidades
  em movimento a 60 FPS (4000 = 78%), o que exigiria ~900 Mbps de saída.
- No protocolo legado (o que o APK Android atual fala), o tráfego por bot é menor (~0,14 KB/s
  por cliente); 30 jogadores com 20 unidades cada (~600 bots) ≈ 2,5 MB/s (~20 Mbps) — cabe,
  mas o APK não fala o modo autoritativo.
- Para passar de ~30 jogadores ou de ~900 unidades ativas: trocar a placa por Gigabit (a
  RTL810xE é Fast Ethernet; o Wi-Fi 7260 é 802.11ac mas instável), aumentar `playerlimit`, e/ou
  reduzir o broadcast global (interesse por região, taxa de eventos menor por cliente).

**Ressalvas:** extrapolação de bots movendo a 10 Hz via `js`, com 1 cliente real (emulador) e
sem combate/construção em massa; rajadas de dano/tile podem elevar o pico; o servidor é
single-threaded (o 2º núcleo fica para GC/OS).

### 9.1 Teste agressivo — bots em movimento a 60 Hz + dano/evento a 10 Hz (28/12/2026, 00:28 UTC)

Para não subestimar, os bots foram forçados ao pior caso determinístico via `js`: teleporte
aleatório **a cada frame (60 Hz)** e, a cada 6 frames (10 Hz), `u.health = maxHealth;
u.damage(1)` + `UnitDamageEvent` em todas as unidades (mantém o total vivo, gera `UNIT_HEALTH`
a 10 Hz por bot além de `UNIT_POSITION`). 10 s por patamar, `Domain`, event log ativo:

| Bots | CPU média | CPU pico | FPS | RSS | Eventos/s |
|---|---|---|---|---|---|
| 500 | 15,1% | 21% | 60 | 276 MB | 13.997 (~28/bot) |
| 1000 | 25,5% | 29% | 60 | 501 MB | 28.024 (~28/bot) |
| 2000 | 54,4% | 66% | 60 | 522 MB | 55.861 (~28/bot) |
| 4000 | 103,7% | 110% | 53 | 532 MB | 93.006 (~23/bot) |

Comparado ao perfil normal (movimento 10 Hz, sem dano: 4000 bots = 78% CPU, 60 FPS, 55.521
ev/s), o agressivo custa ~1,7× mais eventos e ~33% mais CPU por bot; o teto de CPU a 60 FPS
fica em **~3.500 bots agressivos** (4000 já derruba para 53 FPS).

**Estimativa refinada (30 jogadores, link 100 Mbps ≈ 11 MB/s úteis, ~29 B/evento):**

| Perfil por jogador | Unid./jogador | Total | Banda total (30 clientes) | % link | CPU |
|---|---|---|---|---|---|
| normal (10 Hz) | 10 | 300 | 3,6 MB/s | 29% | ~6% |
| normal | 20 | 600 | 7,3 MB/s | 58% | ~12% |
| normal | 30 | 900 | 10,9 MB/s | 87% | ~18% |
| agressivo (60 Hz + dano) | 5 | 150 | 3,7 MB/s | 29% | ~4% |
| agressivo | 10 | 300 | 7,3 MB/s | 58% | ~8% |
| agressivo | 15 | 450 | 11,0 MB/s | 88% | ~12% |
| agressivo | 20 | 600 | 14,6 MB/s | 117% (estoura) | ~16% |

A capacidade do link é aproximadamente `clientes × eventos/s ≤ 380.000` (11 MB/s ÷ 29 B):
com 30 clientes, ~12.600 eventos/s — o que equivale a ~450 bots agressivos ou ~900 bots
normais. A CPU só satura em ~3.500 (agressivo) ou ~5.000 (normal) bots, muito depois de a
rede estourar. Ou seja, **o limite prático de jogadores com o link de 100 Mbps é ~30 jogadores
com até ~15 unidades agressivas (ou ~25–30 normais) cada**; o teste agressivo não muda a
conclusão, só aperta o teto por unidade.

**Observação do arquivamento:** a partida do teste agressivo (1,2 milhão de eventos) foi
arquivada em `/opt/orbital/results/…` com **86 MB** — o `ResultArchiver` funciona, mas o log
de uma partida longa e cheia de eventos pode ficar dezenas de MB no SSD; os artefatos de
teste foram apagados.

### 9.2 PC i7-4770 + Gigabit e a soma dos dois PCs (28/12/2026, 00:35 UTC)

O PC tem **Intel Core i7-4770 @ 3,4 GHz (4 nucleos / 8 threads), 16 GB RAM, Ethernet
Realtek GbE 1 Gbps** e Java 21. Rodei o mesmo jar/flags e o mesmo cenario C no PC, medindo a
CPU do processo pelo `TotalProcessorTime`:

| Bots | CPU media (i7) | CPU pico | FPS | RSS | Eventos/s | (Slax E7400, p/ comparar) |
|---|---|---|---|---|---|---|
| 500 | 12,3% | 26,6% | 61 | 210 MB | 6.291 | 9,2% |
| 1000 | 13,8% | 21,9% | 61 | 261 MB | 12.597 | 14,8% |
| 2000 | 23,4% | 29,7% | 60 | 404 MB | 25.016 | 35,2% |
| 4000 | 41,1% | 59,4% | 61 | 490 MB | 48.966 | 78,0% |

Em 4000 bots o i7 usa 41,1% contra 78,0% do E7400 -> **~1,9x mais rapido por nucleo**. Como a
simulacao e single-threaded, os outros 3 nucleos/8 threads do i7 nao aumentam a capacidade de
um mundo; ajudam so GC/OS.

**Rede:** o PC tem 1 Gbps (~110 MB/s uteis, 10x o Slax). A banda suporta
`clientes x ev/s <= 110 MB/s / 29 B = ~3,8 milhoes` (contra 380 mil no Slax).

**Teto do PC (i7 + Gigabit):**
- 30 clientes: ~126 mil ev/s -> ~9.000 bots normais ou ~4.500 agressivos; a CPU do i7 satura
  por volta de ~9.000-10.000 bots normais (4000 = 41%) ou ~7.000 agressivos - CPU e rede
  empatam perto de 8-9 mil bots normais.
- 100 clientes: ~38 mil ev/s -> ~2.700 bots normais (~27 unidades/jogador) ou ~1.350
  agressivos (~13/jogador).

**Somar os dois PCs:**
- **Dois servidores independentes** (um mundo em cada): a capacidade soma. Slax: ~30
  jogadores, ~900 bots normais ou ~450 agressivos (link 100 Mbps). PC: ~30-100 jogadores,
  ~9.000 bots normais ou ~4.500 agressivos (Gigabit). Total: **~10.000 bots normais ou ~5.000
  agressivos e ~60-130 jogadores**, conforme `playerlimit` e unidades por jogador.
- **Um unico servidor usando os dois PCs: nao soma hoje** - a simulacao e single-threaded e
  nao ha sharding por setor (etapa C8 do plano, nao implementada). O 2o PC so agrega como
  segundo servidor/mundo independente.

**Recomendacao:** mover o servidor principal para o PC (i7 + Gigabit, ~1,9x CPU e 10x rede) e
deixar o Slax como servidor secundario/backup; alternativamente, placa Gigabit no Slax resolve
so a rede - a CPU continua E7400.

### 9.3 Servidores simultaneos por nucleo (Core 2 Duo testado; i7 apenas analisado) - 28/12/2026, 01:04 UTC

**Teste no Core 2 Duo (Slax):** duas instancias do mesmo jar rodando ao mesmo tempo
(`orbital-a` porta 6567/socket 6859 e `orbital-b` porta 6568/socket 6860, tmpfs separados),
cada uma com `host Domain survival` e 4000 bots movendo a 10 Hz, medidos por 10 s:

| Metrica | Valor |
|---|---|
| CPU total (2 processos) | 164,4% media, pico 174% (os 2 nucleos usados) |
| RSS total | 710 MB |
| Eventos/s | 58.423 (A) + 58.778 (B) = ~117.200 (2,1x uma instancia) |
| FPS servidor | 58 (A) / 54 (B) |
| Unidades | 4000 em cada |

**Leitura:** no Core 2 Duo, 2 instancias simultaneas **dobram a capacidade de CPU/eventos**
(8000 bots no total, 117 mil ev/s), com FPS um pouco menor (54-58) e 710 MB de RAM. Mas o
link de 100 Mbps nao acompanha: 117 mil ev/s x 29 B x 30 clientes = ~102 MB/s (816 Mbps) —
o link so atenderia ~3 clientes nesse nivel. O total de jogadores no Slax continua limitado
pela banda (~380 mil clientes x ev/s = ~900 bots normais ou ~450 agressivos, ~30 jogadores),
independentemente de 1 ou 2 instancias. O ganho de CPU so apareceria com link Gigabit
(ai 2 instancias comportariam ~30 clientes com 8000 bots, contra ~900 bots no link atual).

**i7 (nao testado, como pedido):** 4 nucleos/8 threads permitiriam ~4 instancias (~4x CPU,
~36-38 mil bots normais no total a 60 FPS), mas o Gigabit (~3,8 milhoes clientes x ev/s)
limita a ~9.000 bots normais com 30 clientes (ou ~2.700 com 100 clientes) — a mesma ordem de
uma instancia, que ja empata CPU e rede perto de 8-9 mil bots. Ou seja, com o link de 1 Gbps,
servidores simultaneos no i7 **nao aumentam** o total de jogadores; so com link maior
(2,5-10 Gbps) ou reduzindo o broadcast (interesse por regiao) os outros nucleos seriam
aproveitados.

**Onde servidores simultaneos ajudam de fato:** separar mundos/modos (cada instancia e um
mundo, `playerlimit` 30 por instancia), isolar testes e aproveitar nucleos ociosos quando o
link nao e o gargalo. Para um unico mundo, nao soma: a simulacao e single-threaded e nao ha
sharding (etapa C8 nao implementada). Script: `.tools/dual_core2.py`.


### 9.4 Implementacao das duas instancias (28/12/2026, 01:19-01:25 UTC)

As duas instancias foram implementadas no Slax: `orbital-events` (A: 6567/socket 6859,
`/run/orbital/a`, `results/a`, `settings-a.bin`) e `orbital-events-b` (B: 6568/socket 6860,
`/run/orbital/b`, `results/b`, `settings-b.bin`), com tmpfs compartilhado `/run/orbital` (2G),
`orbital-runtime-dirs.service`, agenda unica com campo `instance` e CLI `--instance a|b`.
Validado: `ev-a` e `ev-b` rodaram juntos (6567 e 6568, PIDs distintos) e arquivaram separados
(`results/a`: 5.010 eventos/102 KB; `results/b`: 3.030 eventos/61 KB). Detalhes de instalacao
em `docs/SERVIDOR_EVENTOS_ONLINE.md` (secoes 5, 6 e 10).
