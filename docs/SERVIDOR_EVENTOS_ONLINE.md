# Servidor de eventos online do Orbital (Slax / Debian)

> Os endereços da faixa `192.0.2.0/24` são exemplos. Em PowerShell, defina `$env:ORBITAL_ADB_DEVICE` com o endereço e a porta do aparelho de teste.

**Estado:** documento de arquitetura e operação do servidor dedicado que hospeda as partidas
online e sincroniza os eventos de jogo (posição, dano, itens e atributos), com agenda de
eventos por dia/hora escolhida pelo administrador.

**Ambiente de teste** — Debian 13 (Slax), Java 21.
Os endereços de rede neste guia são exemplos. Substitua-os pelos endereços da sua instalação.

**Acesso** — use uma conta administrativa individual com chave SSH.

> Este documento foi escrito antes da implementação, como pedido. A seção §8 registra o que
> foi realmente executado e medido; o que não foi testado aparece como não testado.

---

## 1. Objetivo e escopo

O servidor é o responsável **apenas** por hospedar e sincronizar as partidas online do
Orbital. Ele:

- roda o `server.jar` do projeto em modo **headless** (`HeadlessApplication`, sem renderização,
  sem sprites, sem áudio — `loadLocales = false`, `headless = true`);
- mantém o **log autoritativo de eventos** (`EventStore`) e o replica aos clientes conectados;
- recebe os comandos de intenção dos jogadores (movimento, mira, tiro) e re-simula no servidor
  — o cliente nunca dita a própria posição;
- executa uma **agenda de eventos** (`config/events.json`): o administrador escolhe o dia e a
  hora de início; o servidor dispara o comando da partida sozinho e a encerra ao fim da
  duração.

O que **não** faz parte do escopo: interface gráfica, loja, login de contas, matchmaking
automático, hospedagem na internet pública (a máquina está na LAN) e alteração das regras dos
modos existentes.

---

## 2. Inventário verificado da máquina (27/12/2026)

| Item | Valor medido |
|---|---|
| SO | Debian GNU/Linux 13 (trixie), `DEBIAN_VERSION_FULL=13.8` |
| Kernel | `6.12.121+deb13-amd64` x86_64 |
| Sistema | Slax |
| Rede | Ethernet e Wi-Fi com endereços atribuídos por DHCP |
| Memória | 3.912 MB total, ~3.239 MB disponíveis, swap 511 MB |
| Disco | overlay 112 GB, 1,5 GB usados, 111 GB livres em `/` |
| init | systemd (`systemctl is-system-running` → `running`) |
| Portas abertas | `22/tcp` (sshd); `127.0.0.1:6859` (console local); `6567/tcp+udp` só enquanto há partida |
| Firewall | `iptables` política `ACCEPT` em INPUT/FORWARD/OUTPUT (sem regras de bloqueio) |
| Relógio | sincronizado (`System clock synchronized: yes`), fuso `Europe/Lisbon` (WET, UTC+0) |
| Java / Python / Node | Java 21 headless e `jq`/`iw`/`ping` instalados nesta tarefa; sem Python/Node |
| Diretórios vazios | `/opt`, `/srv` |
| Administração | Acesso local ou SSH por chave |
| Ambiente gráfico | fluxbox/X presentes, mas o servidor roda sem usá-los |

Confira o endereço atribuído pelo DHCP após mudar de interface.

---

## 3. Arquitetura

```mermaid
flowchart LR
    subgraph Cliente["Cliente Orbital (desktop / Android)"]
        C1["NetClient + OnlineSession\n(EventApplier + WorldEventApplier)"]
        C2["InputSender (canal orbital.input)"]
    end

    subgraph Slax["Slax 192.0.2.11 — server.jar headless"]
        S1["ServerLauncher\nHeadlessApplication"]
        S2["ServerControl\n(console, comandos, socket 6859)"]
        S3["EventScheduler\n(agenda events.json)"]
        S4["EventRecorder\n(ganchos de jogo)"]
        S5["EventStore\nevents/events-*.log (varint + CRC32)"]
        S6["EventReplicator\ncanal orbital.events (lotes)"]
        S7["InputReplicator\n(canal orbital.input)"]
    end

    C2 -->|"intenções por tick"| S7
    S7 --> S1
    S1 --> S4 --> S5 --> S6 -->|"lotes ordenados por seq"| C1
    S3 -->|"comando host-br / stop"| S2
    S2 --> S1
```

### 3.1 Inicialização

`server/src/orbital/server/ServerLauncher.java` sobe o `HeadlessApplication`, cria o
`EventStore` quando `-Dorbital.eventlog=1` e instala `EventRecorder` + `OnlineHolder`
(`EventReplicator`, `KeyframeManager`, `InputReplicator`). Com `-Dorbital.authoritative=1`
o laço de jogo passa a avançar em passos fixos (`orbital.tickrate`, padrão 60 Hz) e o
`NetServer.sync()` deixa de enviar snapshots completos: quem transporta o estado são os
eventos do `EventStore`, agrupados por `EventReplicator.flush()` em um pacote binário
confiável por cliente.

### 3.2 Transporte

- ArcNet sobre **TCP e UDP na porta 6567** (`Vars.port = 6567`, `server.bind(port, port)`).
- Canais binários: `orbital.events` (servidor → cliente, lotes de `EventRecord`) e
  `orbital.input` (cliente → servidor, `InputCommand` de ~10–16 bytes por tick).
- Console de comandos: `stdin` (systemd sem TTY → `Scanner`) e, opcionalmente, socket local
  `127.0.0.1:6859` (`config socketInput true`) para o CLI enviar `events ...` sem abrir SSH.

### 3.3 Formato do evento

Cada registro em `events/events-*.log` é:

```
varint  tamanho do corpo (inclui o CRC)
varint  seq absoluto (o servidor é o único escritor)
varint  tick autoritativo
zigzag  playerId (-1 = servidor)
varint  typeId (EventTypeIds)
varint  tamanho do payload
bytes   payload (varint/zigzag/string; layout por tipo em §4)
u32     CRC32 de seq..payload
```

Um evento típico ocupa ~10–20 bytes. O log é segmentado (32 MB por segmento) e o `seq` é
recuperado na abertura; um registro truncado é detectado pelo CRC e não é aplicado.

### 3.4 Autoridade e entrada

`InputReplicator` guarda os `InputCommand` por tick e `InputSimulator` aplica no servidor:
mira, tiro, boost e vetor de movimento (limitado a 8 por componente, depois multiplicado pela
velocidade da unidade). Posição nunca é copiada do cliente. `TickRng` fixa o RNG por tick
para a simulação ser reproduzível.

---

## 4. Catálogo de eventos

IDs são estáveis (`EventTypeIds`); nunca são renumerados. Payloads usam `EventCodec`
(varint sem sinal, zigzag para negativos, string = varint tamanho + UTF-8).

### 4.1 Já existentes

| ID | Nome | Payload | Gravado? | Aplicado no cliente? |
|---|---|---|---|---|
| 10 | `tile.change` | pos, blockId, teamId | sim | sim |
| 11 | `tile.floor` | pos, floorId | sim | sim |
| 12 | `tile.overlay` | pos, overlayId | sim | sim |
| 13 | `build.begin` | pos, teamId, breaking | sim | não |
| 14 | `build.end` | pos, teamId, breaking | sim | não |
| 15 | `build.destroyed` | pos | sim | sim |
| 16 | `build.team` | pos, teamId, prevTeamId | sim | não |
| 17 | `build.health` | pos, health (centésimos) | **não** (novo) | **não** (novo) |
| 18 | `build.config` | pos, string | sim | sim |
| 20 | `unit.create` | unitId, typeId | sim | não |
| 21 | `unit.spawn` | unitId, typeId, teamId, x, y, rot | **não** (novo) | **não** (novo) |
| 22 | `unit.destroy` | unitId | sim | sim |
| 23 | `bullet.create` | bulletId | sim | não |
| 24 | `unit.command` | — | não | não |
| 25 | `unit.stance` | — | não | não |
| 26 | `unit.position` | unitId, x, y, rot | **não** (novo) | **não** (novo) |
| 27 | `unit.health` | unitId, health (centésimos) | **não** (novo) | **não** (novo) |
| 28 | `unit.attribute` | unitId, chave, valor | **não** (novo) | **não** (novo) |
| 30 | `item.withdraw` | pos, itemId, amount | sim | **não** (novo) |
| 31 | `item.deposit` | pos, itemId, amount | sim | **não** (novo) |
| 32 | `core.items` | — | não | não |
| 40 | `wave` | wave | sim | sim |
| 41 | `game.over` | bool | sim | sim |
| 42 | `chat` | playerId, string | sim | não (chat vai pelo canal legado) |
| 50 | `keyframe` | — | reservado | tratado em `OnlineSession` |

### 4.2 Eventos de posição, dano, itens e atributos (esta entrega)

| Evento | Payload | Quem grava | Quem aplica |
|---|---|---|---|
| `UNIT_SPAWN` (21) | `unitId`, `typeId`, `teamId`, `x*100`, `y*100`, `rot` (zigzag) | `EventRecorder` em `UnitCreateEvent` | `WorldEventApplier`: cria a unidade com o **id do servidor**, `EntityGroup.checkNextId(id)` |
| `UNIT_POSITION` (26) | `unitId`, `x*100`, `y*100`, `rot` (zigzag) | `EventRecorder.sampleUnits()` a cada 100 ms (`-Dorbital.positionInterval`), só quando posição/rotação mudou | `WorldEventApplier`: atualiza `x`, `y`, `rotation` da unidade |
| `UNIT_HEALTH` (27) | `unitId`, `health*100` (zigzag) | `EventRecorder` em `UnitDamageEvent` + amostragem de segurança | `WorldEventApplier`: atualiza `health` |
| `BUILD_HEALTH` (17) | `pos`, `health*100` (zigzag) | `EventRecorder` em `BuildDamageEvent` | `WorldEventApplier`: atualiza `health` da construção |
| `ITEM_WITHDRAW` (30) | `pos`, `itemId`, `amount` | `EventRecorder` em `WithdrawEvent` (já existia) | `WorldEventApplier`: `build.items.remove(item, amount)` |
| `ITEM_DEPOSIT` (31) | `pos`, `itemId`, `amount` | `EventRecorder` em `DepositEvent` (já existia) | `WorldEventApplier`: `build.items.add(item, amount)` |
| `UNIT_ATTRIBUTE` (28) | `unitId`, chave (string), valor (zigzag) | `EventRecorder.sampleUnits()` quando time ou elevação mudam | `WorldEventApplier`: `team` (teamId) e `elevation` (0–100 → 0–1) |

Notas de implementação:

- Posição e saúde são quantizadas em centésimos (`round(valor * 100)`), o que dá resolução
  de 0,01 pixel/HP sem custo de `float` no payload.
- A amostragem de unidades só emite `UNIT_POSITION` para unidades que mudaram (epsilon de
  0,5 px ou 0,01 rad), então unidade parada não gera tráfego.
- Unidades que já existiam quando o servidor abriu (save) entram na primeira amostragem com
  posição, saúde e time.
- `UNIT_SPAWN` substitui `UNIT_CREATE` como evento de criação (o id 20 continua reservado).
- `WorldEventApplier` ignora ids desconhecidos com aviso — cliente antigo não quebra com
  servidor novo; nesse caso o cliente pede keyframe.

---

## 5. Agenda de eventos (o dia/hora escolhido pelo administrador)

### 5.1 Arquivo

`/opt/orbital/config/events.json` (diretório de dados do servidor; é o `config/` relativo ao
`WorkingDirectory`). O servidor relê o arquivo sozinho quando ele muda (verifica a cada 5 s)
e também pelo comando `events reload`.

```json
{
  "version": 1,
  "events": [
    {
      "id": "br-natal",
      "name": "Battle Royale de Natal",
      "start": "2026-12-28T20:00:00-03:00",
      "durationMinutes": 90,
      "command": "host-br",
      "enabled": true
    }
  ]
}
```

| Campo | Obrigatório | Descrição |
|---|---|---|
| `id` | sim | identificador único, `[a-z0-9_-]`; usado pelo CLI e pelo estado |
| `name` | não | nome exibido em `list`/`status` |
| `start` | sim | início: ISO-8601 com offset (`2026-12-28T20:00:00-03:00`), ISO local sem offset (interpretado no fuso do servidor, WET/UTC) ou só data (`2026-12-28` = 00:00 do servidor) |
| `durationMinutes` | não | duração em minutos; ausente ou 0 = o evento não é encerrado automaticamente |
| `command` | não | comando do console a executar no início (padrão `host-br`; também aceita `host <mapa> <modo>`) |
| `enabled` | não | `false` desliga o evento sem removê-lo (padrão `true`) |
| `instance` | não | qual instância executa o evento: `a` (porta 6567, socket 6859) ou `b` (porta 6568, socket 6860); ausente = `a`. O `EventScheduler` de cada instância ignora os eventos da outra |

### 5.2 Regras do agendador

1. O `EventScheduler` verifica a agenda a cada 5 s, na thread principal do servidor.
2. Janela agendada: `[start, start + durationMinutes)`.
   - `agora >= start` e ainda não iniciado e dentro da janela → executa `command` (ex.:
     `host-br`), registra `startedAt` em `config/events-state.json`.
   - Com duração definida, o encerramento conta a partir do instante em que o evento realmente
     começou (`startedAt`): para o agendado é praticamente `start + duração`; para um
     `events start` manual, é `agora + duração`. Ao encerrar, executa `stop` (encerra a partida)
     e registra `endedAt`.
   - `agora >= fim` sem nunca ter iniciado (servidor estava desligado, ou horário passou) →
     não inicia; registra aviso no log. O evento fica "perdido" até o administrador mudar o
     `start`.
   - Servidor reinicia dentro da janela → inicia ao subir (evento em andamento).
3. Estado persistido por instância em `/opt/orbital/config/events-state-a.json` e
   `events-state-b.json`:
   `{"events": {"<id>": {"start": "...", "startedAt": 1798..., "endedAt": 1798...}}}`.
   Se o `start` do JSON for diferente do estado (administrador reagendou), o estado daquele
   evento é descartado e ele pode rodar de novo.
4. `enabled: false` não inicia nem encerra; se o evento já estava ativo e for desabilitado,
   o encerramento por duração continua valendo (para não deixar partida órfã).
5. O agendador não altera regras do modo: apenas chama o comando configurado. `host-br`
   continua sendo o Battle Royale de 8 jogadores já existente.

### 5.3 Comandos do console

| Comando | Efeito |
|---|---|
| `events list` | lista id, início, duração, comando, habilitado e situação (pendente/ativo/concluído/perdido) |
| `events status` | mostra o evento ativo e o próximo a iniciar |
| `events reload` | relê `events.json` do disco agora |
| `events start <id>` | inicia o evento na hora (marca como iniciado pelo administrador) |
| `events stop <id>` | encerra o evento na hora (executa `stop` se ele estiver ativo) |

### 5.4 CLI no servidor: `orbital-events`

Script bash em `/usr/local/bin/orbital-events` (usa `jq` e o socket local da instância —
`127.0.0.1:6859` para A, `127.0.0.1:6860` para B). Ele edita o JSON atomicamente (arquivo
temporário + `mv`), o que faz o servidor recarregar em até 5 s; quando o socket responde,
manda `events reload` na hora. A opção global `--instance a|b` (ou a variável
`ORBITAL_INSTANCE`) escolhe a instância; `add` grava o campo `instance`.

```bash
orbital-events list                                  # instância A (padrão)
orbital-events --instance b list                     # instância B
orbital-events add br-natal "2026-12-28T20:00:00-03:00" --name "Battle Royale de Natal" \
    --duration 90 --command "host-br"                 # evento da instância A
orbital-events --instance b add br-b "2026-12-28T21:00:00-03:00" \
    --duration 60 --command "host Domain survival"    # evento da instância B
orbital-events remove br-natal
orbital-events enable br-natal
orbital-events disable br-natal
orbital-events reload
orbital-events --instance b start br-b
orbital-events --instance b stop br-b
orbital-events status
orbital-events --instance b status
```

`add` valida o horário com `date -d` e recusa id duplicado (para alterar, remova e adicione
de novo, ou edite o JSON).

---

## 6. Instalação no Slax

Tudo abaixo roda como `root` no `192.0.2.11`.

### 6.1 Pacotes

```bash
apt-get update
apt-get install -y openjdk-21-jre-headless jq
java -version    # openjdk 21.x (classe compilada para Java 17 roda no 21)
```

O `openjdk-17-jre-headless` não tem candidato no trixie; o projeto compila com
`sourceCompatibility/targetCompatibility = 17`, então o JRE 21 é compatível.

### 6.2 Usuário e diretórios

```bash
useradd --system --home-dir /opt/orbital --shell /usr/sbin/nologin orbital
mkdir -p /opt/orbital/{config,events,logs}
# server.jar é copiado do projeto (server/build/libs/server-release.jar)
cp server.jar /opt/orbital/server.jar
chown -R orbital:orbital /opt/orbital
```

Layout final (runtime em RAM, resultados no SSD, **duas instâncias** — A e B — para usar os
dois núcleos do Core 2 Duo):

```
SSD — /opt/orbital/            (persistente, escrito raramente)
├── server.jar                 jar headless (fat jar com core + server)
├── config/                    dados persistentes
│   ├── settings-a.bin         config da instância A (porta 6567, socket 6859)
│   ├── settings-b.bin         config da instância B (porta 6568, socket 6860)
│   ├── settings.bin           legado (não usado pelas instâncias)
│   ├── events.json            agenda única (campo "instance": a|b; -Dorbital.events.file)
│   ├── events-state-a.json    estado do agendador da A (gerado)
│   ├── events-state-b.json    estado do agendador da B (gerado)
│   └── rules.hjson            regras padrão do servidor
├── results/                   RESULTADOS das partidas (o único dado gravado durante o jogo)
│   ├── a/<AAAAMMDD-HHMMSS>-<mapa>-<modo>/{events.log,result.json}
│   └── b/<AAAAMMDD-HHMMSS>-<mapa>-<modo>/{events.log,result.json}
└── logs/                      net.log do orbital-netlog (diagnóstico de rede)

RAM — /run/orbital/ (tmpfs 2G, unit run-orbital.mount; some no reboot)
├── a/config/                  cópia de settings-a.bin/rules.hjson (ExecStartPre)
│   └── logs/                  logs do servidor A (Config.logging)
├── a/events/                  log autoritativo da A em streaming
├── b/config/                  cópia de settings-b.bin/rules.hjson
│   └── logs/
└── b/events/                  log autoritativo da B em streaming
```

Cada instância roda **inteira na RAM** (`WorkingDirectory=/run/orbital/a` ou `/b`, tmpfs):
simulação, log de eventos e config de execução. No SSD só entram o jar, a agenda/settings
(lidos), o `net.log` de diagnóstico e os **resultados** de cada partida, gravados pelo
`ResultArchiver` quando a partida termina (`stop`, game over ou shutdown) em `results/a` ou
`results/b` (o `result.json` traz `"instance":"a"` ou `"b"`).

### 6.3 Configuração do servidor

O Arc grava a configuração em `config/settings.bin` (formato binário do próprio Arc, **não** é
JSON). Cada instância tem o seu: `settings-a.bin` e `settings-b.bin` no SSD, copiados para
`/run/orbital/<inst>/config/settings.bin` no `ExecStartPre` e devolvidos no `ExecStopPost`.
O jeito suportado de alterar é o comando `config <chave> <valor>` (rode o jar uma vez com os
comandos como argumento; eles executam no startup e salvam o `settings.bin`):

```bash
# instância A (porta 6567, socket 6859) — a partir do settings.bin existente
cp /opt/orbital/config/settings.bin /opt/orbital/config/settings-a.bin
# instância B (porta 6568, socket 6860)
mkdir -p /tmp/genb && cd /tmp/genb && timeout 20 java -jar /opt/orbital/server.jar "config port 6568,config socketInputPort 6860,config socketInputAddress 127.0.0.1,config socketInput true,config name Orbital-Eventos-B,config logging true"
cp /tmp/genb/config/settings.bin /opt/orbital/config/settings-b.bin && rm -rf /tmp/genb
```

Valores relevantes:

| Chave | A | B | Motivo |
|---|---|---|---|
| `port` | `6567` | `6568` | porta do jogo (TCP+UDP) |
| `socketInput` | `true` | `true` | permite ao CLI enviar comandos no socket local |
| `socketInputPort` | `6859` | `6860` | porta do console local de cada instância |
| `socketInputAddress` | `127.0.0.1` | `127.0.0.1` | só loopback |
| `name` | `Orbital-Eventos` | `Orbital-Eventos-B` | nome exibido na lista de servidores |
| `logging` | `true` | `true` | grava `config/logs/log-N.txt` |

### 6.4 Serviços systemd

Um tmpfs compartilhado pelas duas instâncias e um oneshot que cria as pastas depois do mount:

`/etc/systemd/system/run-orbital.mount`:

```ini
[Unit]
Description=RAM disk (tmpfs) for the Orbital event server instances
Before=orbital-events.service orbital-events-b.service

[Mount]
What=tmpfs
Where=/run/orbital
Type=tmpfs
Options=size=2G,mode=0755

[Install]
WantedBy=multi-user.target
```

`/etc/systemd/system/orbital-runtime-dirs.service`:

```ini
[Unit]
Description=Create RAM runtime directories for Orbital instances A and B
After=run-orbital.mount
Requires=run-orbital.mount
Before=orbital-events.service orbital-events-b.service

[Service]
Type=oneshot
RemainAfterExit=yes
ExecStart=/bin/mkdir -p /run/orbital/a/config /run/orbital/a/events /run/orbital/b/config /run/orbital/b/events
ExecStart=/bin/chown -R orbital:orbital /run/orbital

[Install]
WantedBy=multi-user.target
```

`/etc/systemd/system/orbital-events.service` (A):

```ini
[Unit]
Description=Orbital event server A (headless, runtime in RAM)
After=network-online.target run-orbital.mount orbital-runtime-dirs.service
Wants=network-online.target
Requires=run-orbital.mount orbital-runtime-dirs.service

[Service]
Type=simple
User=orbital
Group=orbital
WorkingDirectory=/run/orbital/a
ExecStartPre=/usr/local/bin/orbital-cpu-performance
ExecStartPre=+/usr/local/bin/orbital-ram-setup a
ExecStart=/usr/bin/java -Xms256m -Xmx1024m -XX:+UseG1GC -XX:MaxGCPauseMillis=50 -XX:DisableExplicitGC -Dorbital.authoritative=1 -Dorbital.eventlog=1 -Dorbital.instance=a -Dorbital.eventlog.dir=/run/orbital/a/events -Dorbital.events.file=/opt/orbital/config/events.json -Dorbital.results.dir=/opt/orbital/results/a -jar /opt/orbital/server.jar
Restart=on-failure
RestartSec=5
StandardInput=null
StandardOutput=journal
StandardError=journal
ExecStopPost=+/usr/local/bin/orbital-ram-sync a

[Install]
WantedBy=multi-user.target
```

`/etc/systemd/system/orbital-events-b.service` (B) é idêntico trocando `a`→`b`, `A`→`B`,
`/run/orbital/a`→`/run/orbital/b` e `/opt/orbital/results/a`→`/opt/orbital/results/b`.

Scripts de apoio (em `deploy/event-server/`):

- `/usr/local/bin/orbital-cpu-performance` — governor `performance` nos dois núcleos.
- `/usr/local/bin/orbital-ram-setup <a|b>` (ExecStartPre, root) — cria
  `/run/orbital/<inst>/{config,events}`, ajusta o dono e copia `settings-<inst>.bin` e
  `rules.hjson` do SSD para a RAM.
- `/usr/local/bin/orbital-ram-sync <a|b>` (ExecStopPost, root) — devolve `settings.bin`
  alterado em runtime para `settings-<inst>.bin` no SSD.

```bash
systemctl daemon-reload
systemctl enable --now run-orbital.mount orbital-runtime-dirs.service
systemctl enable --now orbital-events orbital-events-b
systemctl status orbital-events orbital-events-b --no-pager
journalctl -u orbital-events -n 40 --no-pager
journalctl -u orbital-events-b -n 40 --no-pager
```

Notas:

- `-Dorbital.authoritative=1` e `-Dorbital.eventlog=1` ligam o modo de eventos/autoridade.
  **O cliente precisa das mesmas flags** (`-Dorbital.authoritative=1`) para falar com o
  servidor nesse modo; sem elas o cliente fala o protocolo legado (snapshots) e o servidor
  autoritativo não o atende.
- `StandardInput=null` faz o console entrar no modo `Scanner` (sem JLine) — os comandos vêm
  pelo socket local ou pelo CLI.
- `Restart=on-failure` não reinicia em `exit` limpo.

### 6.5 Portas

```bash
# O iptables do Slax está todo ACCEPT; se um dia houver firewall, liberar:
iptables -A INPUT -p tcp --dport 6567 -j ACCEPT
iptables -A INPUT -p udp --dport 6567 -j ACCEPT
```

Conferir depois de subir: `ss -tlnp | grep 6567` (A) e `ss -tlnp | grep 6568` (B), e o
mesmo com `-ulnp`; a porta só é aberta quando um evento/partida começa — antes disso o servidor
está em `State.menu`. Os consoles locais ficam em `127.0.0.1:6859` (A) e `127.0.0.1:6860` (B).
Se houver firewall, liberar também `6568/tcp` e `6568/udp`.

### 6.6 Atualização do jar

```bash
# no PC de build
bash ./gradlew :server:dist --no-daemon
# copiar server/build/libs/server-release.jar -> /opt/orbital/server.jar
systemctl restart orbital-events orbital-events-b
```

---

## 7. Operação

- **Ver o que está acontecendo:** `journalctl -u orbital-events -f` (log do processo) e
  `orbital-events list` / `orbital-events status`.
- **Log de eventos (streaming):** em `/run/orbital/events/events-*.log` (RAM, formato §3.3);
  some no reboot. É o log vivo da sessão, não o resultado arquivado.
- **Instâncias:** `orbital-events` (A: porta 6567, socket 6859, `results/a`) e
  `orbital-events-b` (B: porta 6568, socket 6860, `results/b`). Cada uma usa 1 núcleo; o
  `orbital-runtime-dirs.service` e o `run-orbital.mount` são pré-requisitos das duas.
  `orbital-events --instance b status` fala com a B; sem `--instance`, com a A.
- **Resultados das partidas (SSD):** ao terminar cada partida (`stop`, game over ou shutdown)
  o `ResultArchiver` grava em `/opt/orbital/results/<instancia>/<AAAAMMDD-HHMMSS>-<mapa>-<modo>/`
  (a instância A em `results/a`, a B em `results/b`; `result.json` traz `"instance"`):
  `events.log` (somente os eventos daquela partida, com header próprio) e `result.json`
  (`map`, `mode`, `startedAt`, `endedAt`, `durationSeconds`, `firstSeq`, `lastSeq`, `events`,
  `logBytes`, `reason`). Partida sem eventos não gera pasta. Exemplo real de 27/12/2026:
  `result.json` com 4.280 eventos, 89.364 bytes, `reason: end`.
- **Agendar:** editar `events.json` pelo CLI ou à mão; o servidor recarrega sozinho (lê
  `/opt/orbital/config/events.json` via `-Dorbital.events.file`, mesmo rodando da RAM).
- **Teste rápido:** `orbital-events add teste "<agora+2min>" --duration 3`, acompanhar o
  journal até aparecer `Battle Royale hosted. Waiting for 8 players...`, depois
  `orbital-events remove teste` e `orbital-events stop teste` se necessário.
- **Parar/religar:** `systemctl stop orbital-events` / `systemctl start orbital-events`.
- **Diagnóstico de porta:** `ss -tlnp | grep 6567`; teste TCP externo com
  `python -c "import socket; socket.create_connection(('192.0.2.11', 6567), 3)"` (de outra
  máquina da LAN).
- **Console remoto:** `printf 'events status\n' | nc 127.0.0.1 6859` (ou via CLI).

### 7.1 Diagnóstico de rede (`orbital-netlog`)

Como o Slax usa Wi-Fi e já houve queda de rede no meio de um upload, o coletor
`/usr/local/bin/orbital-netlog` grava uma linha a cada 15 s em
`/opt/orbital/logs/net.log` (rotaciona em 5 MB para `net.log.1`). Ele é um serviço systemd
próprio (`orbital-netlog.service`, `Restart=always`), independente do servidor de eventos.

O que cada linha traz (formato `chave=valor`, fácil de filtrar com `grep`/`awk`):

| Campo | Origem |
|---|---|
| `up=…s` | uptime do sistema (mostra se houve reboot) |
| `iface`, `state`, `carrier` | `/sys/class/net/<iface>` — interface da rota default (cabo ou Wi-Fi; `NETLOG_IFACE` força outra) |
| `ip`, `gw` | `ip -4 addr` e rota default |
| `wifi_if` | interface Wi-Fi monitorada (a própria `iface` se for wireless; senão a primeira wireless, ex. `wlp1s0` mesmo com o cabo ativo) |
| `wifi`, `ssid`, `bssid`, `freq`, `signal`, `link`, `bitrate` | `/proc/net/wireless`, `iw dev <wifi_if> link`, fallback `wpa_cli status` |
| `ping=…ms/…%` | `ping -c 2 -W 1 -I <iface> <gateway>` (média e perda; `timeout`/`loss100%` quando não responde) |
| `svc`, `tcp6567`, `udp6567`, `sock6859` | `systemctl is-active orbital-events` e `ss` |
| `rx_bps`, `tx_bps`, `rx_err`, `tx_err`, `rx_drop`, `tx_drop`, `d_rxerr`, `d_txerr`, `d_rxdrop`, `d_txdrop` | contadores de `/sys/class/net/<iface>/statistics` e deltas desde a amostra anterior |

Além das amostras, ele grava linhas `EVENT` quando algo muda:

- `EVENT state … -> …`, `EVENT carrier … -> …`, `EVENT ip … -> …`;
- `EVENT link-down …` (primeiro instante sem link/IP) e `EVENT link-up after Ns …` (duração da queda);
- `EVENT ping-fail gw=… ping=…`;
- `EVT kernel: …` (wpa/wlan/firmware/deauth/timeout do driver desde a última amostra) e
  `EVT orbital-events: …` (avisos/erros do servidor no período).

Instalação (executada em 27/12/2026, 22:29 UTC, no `192.0.2.12`):

```bash
apt-get install -y iw iputils-ping      # se ainda não existirem
cp orbital-netlog /usr/local/bin/orbital-netlog && chmod +x /usr/local/bin/orbital-netlog
cp orbital-netlog.service /etc/systemd/system/
systemctl daemon-reload && systemctl enable --now orbital-netlog
tail -n 30 /opt/orbital/logs/net.log
```

Leitura rápida:

```bash
grep -E 'EVENT|EVT' /opt/orbital/logs/net.log | tail -40    # quedas e eventos do driver/wpa
grep -E 'ping=(timeout|loss)|carrier=0' /opt/orbital/logs/net.log | tail -20
awk '/iface=/{for(i=1;i<=NF;i++) if($i ~ /^(signal|ping|rx_drop|d_rxdrop)=/) printf "%s ", $i; print ""}' \
    /opt/orbital/logs/net.log | tail -20                  # sinal x perda x drops ao longo do tempo
```

`orbital-netlog --once` faz uma amostra única (teste). Se o log parar de repente, o último
carimbo é o instante em que a máquina perdeu o link ou reiniciou; a próxima execução abre um
cabeçalho `==== boot … ====` com o novo `boot_id`.

---

## 8. Validação

Critérios de aceite desta entrega:

1. `systemctl is-active orbital-events` → `active`.
2. O serviço sobe sem exceções no journal e cria `config/events.json`/`events-state.json`.
3. Um evento agendado para `agora + 2 min` com `command: "host-br"` inicia sozinho no
   horário (log `Battle Royale hosted...`) e é encerrado ao fim da duração (`Stopped server.`).
4. `ss` mostra 6567/TCP e 6567/UDP durante o evento.
5. `orbital-events list/status/reload` funcionam; editar o JSON pelo CLI é recarregado pelo
   servidor sem reiniciar.
6. Testes JVM do log de eventos e do applier passam (`:tests:test --tests
   "orbital.net.events.*" --tests "orbital.net.online.*"`).

Resultados medidos: ver §10 (preenchido ao final da implementação).

---

## 9. Riscos, limites e decisões pendentes

- Configure uma conta administrativa com chave SSH e substitua as senhas padrão
  antes de disponibilizar o servidor na rede.
- **Rede local apenas:** o transporte do jogo é ArcNet puro (TCP/UDP 6567), sem TLS. Não
  expor a porta na internet sem VPN/proxy.
- **IP .12 vs .59:** o `.12` não respondeu; se o servidor alterna de IP por DHCP, reservar o
  IP no roteador ou fixar no Slax.
- **Modo autoritativo ainda é experimental no cliente:** ele só é ativado com
  `-Dorbital.authoritative=1` dos dois lados. No desktop isso é uma flag de linha de comando;
  no Android exigiria uma configuração de build/flag. Sem isso, o servidor autoritativo não
  aceita o cliente legado.
- **`host-br` é fixo em 8 jogadores** e espera todos; um evento agendado com `host-br` abre a
  partida e fica aguardando conexões até a duração acabar (`stop`).
- **O servidor não valida anti-cheat de economia** (C7/C2 do plano de servidor): o log de
  eventos e a re-simulação de input são a base, mas não há contas nem carteira.
- **Sem autenticação no CLI:** quem tem acesso ao shell/socket local controla a agenda.
- **`WorldEventApplier` não testado em partida real** nesta entrega: a validação de campo
  (dois clientes, unidade andando, dano, item) depende de um cliente com a mesma flag
  `-Dorbital.authoritative=1` e deve ser feita em seguida.

---

## 10. Registro de execução (evidências)

> Execução em 27/12/2026 (horários do servidor em UTC/WET). Cada linha só entrou aqui depois de
> observada.

| Passo | Evidência | Resultado |
|---|---|---|
| Conexão SSH | Sessão administrativa | OK em Debian 13 |
| `192.0.2.12` | ping/ARP/timeout em 9 portas | inacessível nesta sessão |
| Pacotes | `apt-get install openjdk-21-jre-headless jq` | OK — `openjdk 21.0.13.1`, `jq-1.7` |
| Usuário/diretórios | `useradd orbital`, `/opt/orbital/{config,events,logs}` | OK |
| Jar | upload SFTP de `server-release.jar` (65,9 MB) | OK — sha256 conferido (`131ff12d…`) |
| Bug corrigido no startup | `-Dorbital.authoritative=1` com `-Dorbital.eventlog=1` falhava com `Vars.netServer is null` | `ServerLauncher` passou a criar `netServer` antes do event log; log seguinte: `[eventstore] enabled … (authoritative=true)` e `[online] input channel installed` |
| Configuração | `config socketInput true`, `socketInputPort 6859`, `socketInputAddress 127.0.0.1`, `name Orbital-Eventos`, `logging true` | gravados em `config/settings.bin`; após restart o socket `127.0.0.1:6859` subiu |
| Serviço | `systemctl enable --now orbital-events` | `active`; `Server loaded. Type 'help' for help.`; `[events] agenda loaded: 0 valid…` |
| CLI | `orbital-events list`, `status`, `add`, `remove`, `reload` | OK — `add` gravou `events.json`; `list`/`status` responderam pelo socket |
| Evento agendado (automático) | `teste-agenda` para `21:55:49Z`, duração 2 min, `host-br` | às `21:55:49` → `[events] starting 'teste-agenda'`; `Opened a server on port 6567`; `Battle Royale hosted. Waiting for 8 players...`; `ss`: 6567/TCP e 6567/UDP escutando |
| Encerramento por duração | às `21:57:49` (exatos 2 min) | `[events] event 'teste-agenda' reached its duration; stopping the match` + `Stopped server.`; porta 6567 fechada; `events-state.json` com `startedAt`/`endedAt` |
| `start`/`stop` manual | `orbital-events start teste-manual` (agendado para +10 min) | **bug encontrado e corrigido**: o encerramento usava o `start` agendado, já vencido, e parava o evento em ~5 s; passou a contar a duração a partir de `startedAt` real. Recompilado e reenviado (`25caa7f0…`): `start` manteve `hosting=yes | active=teste-manual`, `stop` encerrou com `Stopped server.` |
| Refinamentos finais | mensagem de encerramento manual e limpeza de estado órfão em `reload()` | compilados (`be286d1a…`); upload interrompido pela queda de rede (ver incidente) e **concluído às 22:29 UTC** em `192.0.2.12` via `server.jar.new` + hash + `mv` + restart |
| Retomada em `192.0.2.12` (22:28 UTC) | host respondeu em `enp2s0` (cabo); `server.jar` no disco estava truncado (54.493.184 B, `unzip -t` inválido) porque o SFTP caiu no meio, mas o Java (PID 7962, iniciado 21:59:37) seguia rodando o jar bom em memória | risco eliminado: `server.jar.new` enviado (65.949.756 B), sha256 `be286d1abb89bf77032ffa9788d72f4fcc19beb9ac9ff1a0814b89c099e3d95f` conferido, `mv` + `systemctl restart` → `active`, `[eventstore] enabled … (authoritative=true)`, `[online] input channel installed`, `Server loaded` |
| Diagnóstico de rede | `orbital-netlog` instalado (`iw` e `iputils-ping` também) e ativo (`systemctl is-active orbital-netlog` → `active`) | linhas reais: `iface=enp2s0 state=up carrier=1 ip=192.0.2.12/24 gw=192.0.2.13 wifi_if=wlp1s0 wifi=disconnected … ping=1.649ms/0% svc=active sock6859=yes rx_bps=71 tx_bps=60 rx_err=0 …` |
| Testes JVM | `:tests:test --tests "orbital.net.events.*" --tests "orbital.net.online.*"` | 37 testes em 9 suítes, 0 falhas (inclui `OnlineEventPayloadTest`, 5 novos) |
| Desempenho por modo (27/12, 22:44–22:53 UTC) | ADB em `$env:ORBITAL_ADB_DEVICE` + instância legada temporária `orbital-perf` | ver [RELATORIO_DESEMPENHO_SERVIDOR.md](RELATORIO_DESEMPENHO_SERVIDOR.md): 4 modos no Glacier + `host-br`, 1 jogador, CPU média 0,7–2,0% (pico 27% no BR), RSS ~370 MB, 60 FPS; **o APK Android 2.2.0 não fala o modo autoritativo** (cai com timeout de snapshots UDP em ~20 s) — teste feito no protocolo legado; serviço oficial restaurado depois |
| Teste de estresse (27/12, 23:05–23:17 UTC) | bots via console `js` (Rhino), mapa `Domain` 494×494, 1 jogador no emulador (legado) | legado com 2001 bots: 50% CPU (pico 62%), 60 FPS, UDP 1278 pps; autoritativo com 2000 bots em movimento (10 Hz): 103% CPU, 10 FPS, 183.319 eventos em ~1 min (~3 mil/s; pico 5,8 mil/s), log 5,3 MB. **Bug corrigido:** `EventStore.forEachFrom()` não descarregava o buffer → `EOFException` em loop no `EventReplicator`; jar `a0d8587e…` reenviado, 0 erros depois, testes verdes. Log de teste apagado, serviço em menu. |
| Otimizações de desempenho (27/12, 23:25–23:50 UTC) | jar `207cdd8b…`: deque de 65.536 eventos no `EventStore` (replicator sem reler o disco), codec sem alocação por evento, helpers diretos no `EventRecorder`, `rawPayload`, lote só com conexão; JVM G1/`Xms512m`, governor `performance`; log à prova de registro parcial (truncamento no `open()`) + shutdown hook | cenário C (bots movendo 10 Hz): 500→9,2% CPU/60 FPS; 1000→14,8%/60; 2000→35,2%/60 (antes 103,5%/10); 4000→78,0%/60, 55.521 eventos/s. `EventLogTest.storeRecoversFromTornTail` novo; 38 testes em 9 suítes verdes. Ver [RELATORIO_DESEMPENHO_SERVIDOR.md](RELATORIO_DESEMPENHO_SERVIDOR.md) §7. |
| Duas instâncias no Core 2 Duo (28/12, 01:19–01:25 UTC) | jar `32e79b1d…`: `-Dorbital.instance=a|b`, agenda única com campo `instance`, estado `events-state-a/b.json`, CLI `--instance`; `orbital-events.service` + `orbital-events-b.service`, `orbital-runtime-dirs.service`, `run-orbital.mount` 2G, `/run/orbital/a` e `/b`, `results/a` e `results/b`, `settings-a/b.bin`, `orbital-ram-setup/sync <a|b>` | as duas `active`; sockets 6859/6860; `ev-a` em A e `ev-b` em B iniciaram juntos (6567 e 6568 escutando, PIDs distintos); `stop` nos dois → `archived 5010 events (102 KB)` em `results/a/...` (`"instance":"a"`) e `3030 events (61 KB)` em `results/b/...` (`"instance":"b"`); agenda vazia e results limpos depois; testes de eventos/online verdes |
| Runtime em RAM + resultados no SSD (28/12, 00:14–00:16 UTC) | jar `b7bcbefd…`; `run-orbital.mount` (tmpfs 1G em `/run/orbital`); `WorkingDirectory=/run/orbital`; `-Dorbital.eventlog.dir=/run/orbital/events`, `-Dorbital.events.file=/opt/orbital/config/events.json`, `-Dorbital.results.dir=/opt/orbital/results`; scripts `orbital-ram-setup`/`orbital-ram-sync`; `EventStore.writeTo` + `ResultArchiver` | `[eventstore] enabled at /run/orbital/events`; partida de teste com 40 bots movendo: `[results] archived 4280 events (87 KB)` em `/opt/orbital/results/20261228-001455-Domain-survival/` (`events.log` 89.364 B + `result.json` com `events:4280, lastSeq:4279, durationSeconds:23, reason:end`); tmpfs em 100K; agenda no SSD via CLI recarregou (`agenda loaded: 1 valid` → `0 valid` após remover). `EventLogTest` 9 (novo `storeExportsFromSeq`), 39 testes em 9 suítes verdes. Artefatos de teste apagados; serviço em menu, results vazio. |

### Incidente de rede (27/12/2026, ~22:10 UTC) — resolvido

- Durante o upload do jar final (`be286d1a…`), a conexão SFTP caiu com
  `Connection reset by peer`; em seguida o `192.0.2.11` (Wi-Fi) deixou de responder ARP, ping
  e SSH (o gateway `192.0.2.13` continuava respondendo).
- O `sftp.put` sobrescreve o destino: o `server.jar` ficou truncado no disco (54,5 MB, zip
  inválido). O processo Java já em execução (PID 7962) continuava com o jar anterior carregado
  em memória — por isso o serviço seguia `active` e respondendo, mas um restart quebraria.
- **Resolvido às 22:29 UTC:** o host reapareceu em `192.0.2.12` pela Ethernet (`enp2s0`);
  `server.jar.new` foi enviado, o sha256 `be286d1a…` conferido, `mv` + `systemctl restart`
  aplicados e o serviço subiu limpo com o jar final. **Regra adotada:** sempre enviar para
  `.new`, conferir o hash e só então trocar.
- O coletor `orbital-netlog` foi instalado e ativado no mesmo horário; o IP agora é
  `192.0.2.12` (cabo). O Wi-Fi `wlp1s0` continua presente e aparece como `wifi=disconnected`
  enquanto o cabo é a rota default.

### Pendências

1. Validar em partida real com um cliente `-Dorbital.authoritative=1`: dois clientes, unidade
   andando (UNIT_POSITION), dano (UNIT_HEALTH/BUILD_HEALTH), item (ITEM_DEPOSIT/WITHDRAW) e
   atributo (UNIT_ATTRIBUTE). Não testado nesta sessão — só os payloads e o applier em JVM.
2. Fixar o IP do Slax (reserva DHCP) — o host já trocou de `.59` (Wi-Fi) para `.12` (cabo) no
   mesmo dia; com o cabo `enp2s0` a conexão ficou estável durante a retomada.
3. Verificar as chaves SSH e a política de acesso administrativo.
