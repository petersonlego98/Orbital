# Pack completo de prompts Lyria 3 — substituir todas as músicas do jogo

Numeração contínua dos prompts já usados (1 = boss atual, 2 = ambiente Krios, 3 = drone dark).
**Regra de nome:** gere o prompt N, baixe como `N<Algo>.mp3` na pasta do Drive, e depois é só
substituir o arquivo do slot (coluna direita) em `core/assets/music/` — uso o script
`tools/lyria_loop.py` pra cortar em 30s com emenda perfeita, como fiz com os três primeiros.

Especificação padrão (já embutida nos prompts): 30 segundos exatos, loop contínuo que termina
onde começa, sem vocais, instrumental. Exceção: o prompt 7 (land) é um sting curto one-shot.

| Prompt | Baixar como | Substitui | Toca quando |
|---:|---|---|---|
| 4 | `4MainMenu.mp3` | `menu.ogg` | menu principal |
| 5 | `5StarMapLaunch.mp3` | `launch.ogg` | mapa estelar / tela do planeta |
| 6 | `6EditorAmbient.mp3` | `editor.ogg` | editor de mapas |
| 7 | `7LandingSting.mp3` | `land.ogg` | pouso do núcleo (sting ~10s) |
| 8 | `8FineCalm.mp3` | `fine.ogg` | rotação ambiente (pausa calma) |
| 9 | `9DawnPatrol.mp3` | `game1.ogg` | ambiente |
| 10 | `10DarkPulse.mp3` | `game2.ogg` | dark + boss (alt) |
| 11 | `11OrbitalDrift.mp3` | `game3.ogg` | ambiente |
| 12 | `12IronFoundry.mp3` | `game4.ogg` | dark |
| 13 | `13SurgeDrive.mp3` | `game5.ogg` | dark + boss (alt) |
| 14 | `14GlassMelody.mp3` | `game6.ogg` | ambiente |
| 15 | `15DreadDrone.mp3` | `game7.ogg` | dark |
| 16 | `16BrightVoyage.mp3` | `game8.ogg` | ambiente |
| 17 | `17NostalgiaOrbit.mp3` | `game9.ogg` | ambiente |
| 18 | `18BossAnvil.mp3` | `boss1.ogg` | boss |
| 19 | `19BossFrenzy.mp3` | `boss2.ogg` | boss |

---

**Prompt 4 → `menu.ogg`**
> Cinematic sci-fi main theme loop, exactly 30 seconds, seamless loop ending where it begins. Slow, cathedral-like synth strings over a deep sub pulse, minor key with a hopeful lift at the end, sparse piano notes, sense of scale and a dying star. No vocals, instrumental only. Should feel iconic after the 100th time heard in a menu.

**Prompt 5 → `launch.ogg`**
> Stargazing ambience loop, exactly 30 seconds, seamless loop. Bright ascending synth arpeggio over warm pads, gentle forward motion like travelling through a star map, major key shimmer, soft electronic pulse. No vocals, instrumental only. Anticipation and wonder, never tense.

**Prompt 6 → `editor.ogg`**
> Neutral ambient work loop, exactly 30 seconds, seamless loop. Very calm lo-fi synth pads, soft ticking pulse at 70 BPM, occasional glassy pluck, completely unobtrusive so it can sit under hours of map editing. No vocals, no melody hook, instrumental only.

**Prompt 7 → `land.ogg`** (sting one-shot, NÃO precisa loopar; peça ~10 segundos)
> Landing sting, about 10 seconds, one-shot: deep sub impact, rising metallic swell, warm orchestral-synth bloom resolving into a calm sustained chord that fades to silence. Triumphant but gentle, like touching down on a new world. No vocals, instrumental only.

**Prompt 8 → `fine.ogg`**
> Gentle closing ambience loop, exactly 30 seconds, seamless loop. Soft piano-like synth notes over warm major pads, slow breathing rhythm, nostalgic calm after a long campaign. No vocals, instrumental only. The quietest track in the game.

**Prompt 9 → `game1.ogg`**
> Dawn exploration ambience loop, exactly 30 seconds, seamless loop. Warm major-key pads, slow synth arpeggio waking up like sunrise over a colony, soft sub pulse, hopeful and calm. No vocals, instrumental only.

**Prompt 10 → `game2.ogg`**
> Dark tension loop, exactly 30 seconds, seamless loop. Minor-key pulsing bass at 100 BPM, cold synth stabs, distant industrial clanks, anxiety that never resolves. No vocals, instrumental only. Also works under boss fights.

**Prompt 11 → `game3.ogg`**
> Floating orbital ambience loop, exactly 30 seconds, seamless loop. Weightless synth arpeggios drifting over soft pads, slow 80 BPM pulse, sense of free fall above a planet. No vocals, instrumental only.

**Prompt 12 → `game4.ogg`**
> Heavy industrial drone loop, exactly 30 seconds, seamless loop. Low forged-iron resonance, slow metallic impacts, deep minor drone, sparks-and-furnace atmosphere. No vocals, no beat melody, instrumental only. Dread through weight, not speed.

**Prompt 13 → `game5.ogg`**
> Driving dark energy loop, exactly 30 seconds, seamless loop. Fast minor-key synthwave bass at 115 BPM, nervous arpeggio, urgent but controlled. No vocals, instrumental only. Works for danger moments and as a boss alternate.

**Prompt 14 → `game6.ogg`**
> Melodic glass ambience loop, exactly 30 seconds, seamless loop. Gentle music-box synth melody over soft pads, unhurried 75 BPM, crystal-clear and calm. No vocals, instrumental only.

**Prompt 15 → `game7.ogg`**
> Sparse dread drone loop, exactly 30 seconds, seamless loop. Almost silence: a single low minor drone slowly breathing, rare distant metallic screech, deep sub pulse every few seconds. No beat, no vocals, instrumental only. Fear through emptiness.

**Prompt 16 → `game8.ogg`**
> Bright voyage ambience loop, exactly 30 seconds, seamless loop. Uplifting major-key pads, gentle forward synth pulse at 90 BPM, sense of a long journey going well. No vocals, instrumental only.

**Prompt 17 → `game9.ogg`**
> Nostalgic orbit ambience loop, exactly 30 seconds, seamless loop. Warm analog-style pads, slow major-key melody fragments, tape-warm and sentimental, like remembering a home planet. No vocals, instrumental only.

**Prompt 18 → `boss1.ogg`**
> Epic boss battle loop, exactly 30 seconds, seamless loop ending where it begins. Heavy orchestral-synth hybrid at 110 BPM, pounding taiko-like drums, minor-key brass-synth stabs, relentless but regal. No vocals, instrumental only. A capital ship duel.

**Prompt 19 → `boss2.ogg`**
> Frantic boss battle loop, exactly 30 seconds, seamless loop. Faster and more aggressive than a typical boss track: 125 BPM driving bass, glitchy metallic percussion, dissonant stabs, controlled chaos. No vocals, instrumental only. Desperate last-stand energy.
