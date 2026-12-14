# Loops de 30s via Lyria 3 (Gemini)

**Estado atual: os loops do jogo já são as versões do Lyria 3** (o número no nome do arquivo
original é o número do prompt abaixo):

| Prompt | Arquivo gerado | Slot no jogo |
|---|---|---|
| 1 (boss) | `1Terminal_Ember.mp3` → `core/assets/music/broodmother.ogg` | lista de boss (`SoundControl.bossMusic`) |
| 2 (ambiente) | `2The_Sunken_Horizon.mp3` → `core/assets/music/kriosEmber.ogg` | `ambientMusic` do Krios-0 |
| 3 (drone dark) | `3Cold_Iron_Maw.mp3` → `core/assets/music/coldIronMaw.ogg` | rodízio `darkMusic` |

Os MP3s vieram com ~62–67s; foram cortados em 30s com crossfade de 500ms na emenda + assentamento
final de 30ms (salto na costura = 0) e pico normalizado em 0,89. Para gerar uma versão nova de
qualquer loop, gere com o prompt correspondente e **substitua o arquivo mantendo o nome do slot**
(`broodmother.ogg`, `kriosEmber.ogg`, `coldIronMaw.ogg`) — o jogo pega pelo nome, sem tocar em código.

## Especificação (vale pra qualquer loop novo)

- **30 segundos exatos**, loop contínuo, **mesmo acorde/energia no começo e no fim** (peça "seamless loop, ends where it begins")
- Exportar em **OGG Vorbis**, ~44,1kHz se o Lyria permitir; cortar exatamente em 30s na ida e volta do último acorde pro primeiro evita clique na emenda
- Pico abaixo de 0dBFS (sem clipar), sem fade-out no fim (fade no fim = buraco audível a cada volta)
- Nomes finais: `broodmother.ogg` (boss) e `kriosEmber.ogg` (ambiente Krios-0), em `core/assets/music/`

## Prompt 1 — Boss (broodmother.ogg)

> Dark sci-fi boss battle loop, exactly 30 seconds, seamless loop that ends on the same chord it starts with. 96 BPM, A minor. Deep sub-bass heartbeat pulse, minor-key synthwave bassline, sparse metallic lead plucks, distant industrial percussion, cinematic tension building but never resolving. No vocals, no melody hook, instrumental only. Moody, oppressive, ember-red dystopia under a dying star.

## Prompt 2 — Ambiente Krios-0 (kriosEmber.ogg)

> Ambient space drone loop, exactly 30 seconds, seamless loop. Slow evolving minor pad (Am9 to Fmaj9 to Em9 feel), deep sub drone at 55Hz, sparse glassy bell notes, soft wind noise like air over scorched desert. Very sparse, melancholic, endless twilight. No beat, no vocals, instrumental only. Should sit quietly under gameplay for minutes without drawing attention.

## Prompt 3 — Drone dark (`coldIronMaw.ogg`, rodízio dark)

> Slow ominous synth drone, single low pulse every few seconds, 30 second seamless loop, A minor, deep sub at 55Hz, distant metallic screech swells. No beat, no vocals.
