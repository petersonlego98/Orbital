# Progressão offline (Offline Progression / Time-Based Progression)

Documento de design. Descreve como o Orbital pode continuar "andando" enquanto o
jogador está fora, sem servidor permanente e sem manter o jogo executando.

Status: **implementado** — `orbital.game.OfflineProgression`, processada uma vez por
lançamento no primeiro frame da UI. Conclui offline a pesquisa de artefatos
(`ExpeditionClock.processDueArtifacts`), upgrades de módulo (agora com timestamp de término
persistido em `ModuleLevels`) e a produção de setores capturados (mesma fórmula do `Universe`:
`production.mean` × segundos creditados, limitada pela capacidade de armazenamento do setor,
guardada no próprio setor). Sempre respeitando o cursor `offline-last-processed-at` e o teto
offline, cujo nível vem do maior nível de módulo alcançado (ou do valor em `offline-cap-level`,
o maior dos dois). O retorno é mostrado no diálogo `OfflineReturnDialog`.

## Conceito

O jogo não precisa rodar para o tempo passar. Em vez de um temporizador em
segundo plano, cada processo de longa duração guarda **quando começou** (e
quanto dura). Ao abrir o jogo de novo, calcula-se o tempo decorrido e
finaliza-se o que venceu nesse meio-tempo:

```
decorrido = agora - inicio
concluido = decorrido >= duracao
```

Exemplo: uma fábrica leva 4 h. O jogador fecha o jogo com 1 h decorrida e volta
4 h depois — a construção está pronta, sem nenhum ciclo de simulação rodando
enquanto ele estava fora.

Para produção contínua, o ganho é proporcional ao tempo parado:

```
ganho = taxaDeProducao × tempoDecorridoLimitado
```

Uma instalação de 100 petrônios/h em 8 h parado rende 800 petrônios creditados
na volta — sem simular 8 h de ticks.

## O que já existe (não reinventar)

O Orbital já usa tempo de relógio (wall-clock) em `orbital.game.ExpeditionClock`:

- `expedition-started-at` em `Core.settings`: o prazo da expedição continua
  contando **com o jogo fechado** (`remainingMillis()` compara
  `System.currentTimeMillis()` com o timestamp salvo);
- `expedition-artifact-finish`: a pesquisa de artefato guarda a hora em que
  termina, então concluir offline já é o comportamento natural desse sistema;
- `SaveMeta.timestamp` guarda quando cada save foi gravado.

A progressão offline é a generalização desse padrão: o mesmo truque de
"salvar o timestamp, comparar na volta", aplicado à economia persistente do
jogador (e não só à expedição).

## Adaptação à arquitetura do Orbital

A proposta original pressupunha um módulo C++ separado
(`offline_engine.cpp`, `save_manager.cpp`...). O Orbital é Java/libGDX, então o
equivalente fica no próprio código, reaproveitando o que já existe:

| Responsabilidade | Onde encaixa |
|---|---|
| Calcular tempo decorrido / teto offline | nova classe `orbital.game.OfflineProgression` (mesmo pacote do `ExpeditionClock`) |
| Persistir timestamps e o último processamento | `Core.settings` (como o `ExpeditionClock` faz) |
| Creditar recursos ganhos | Produção vai para o armazenamento do próprio setor (`sector.info.items`, como no `Universe`); artefatos de logística continuam indo para `GlobalInventory.add(ItemSeq)` |
| Concluir pesquisas/artefatos vencidos | `ExpeditionClock` (já guarda `artifactFinish`) |
| Mostrar o relatório de retorno | diálogo novo, no fluxo de `PlanetDialog`/menu principal |
| Sincronizar depois | EOS/nuvem existente apenas transporta o save já processado (ver `PLAY_GAMES_CLOUD_SAVE.md`) |

Nada de engine separada, nada de servidor: é uma classe a mais no pacote `game`
e reuso de `Core.settings` + `GlobalInventory`.

## Modelo de dados

Por processo em andamento, só dois dados bastam (em milissegundos, igual ao
`ExpeditionClock`):

```java
long inicioMillis;   // System.currentTimeMillis() ao iniciar
long duracaoMillis;  // ex.: 4 h = 14_400_000 ms
```

E um cursor global anti-duplicação:

```java
long lastProcessedAt; // último instante já creditado
```

Na abertura do jogo:

```java
long agora = System.currentTimeMillis();
long decorrido = clamp(agora - lastProcessedAt, 0, tetoOfflineMillis);
// processa eventos vencidos em (lastProcessedAt, lastProcessedAt + decorrido]
// credita ganhos, conclui o que venceu...
lastProcessedAt = agora; // só depois de creditar; salvar em seguida
settings.forceSave();
```

Salvar `lastProcessedAt` **depois** de creditar (e persistir logo em seguida)
garante idempotência: se o jogo fechar no meio, o intervalo é reprocessado —
nunca creditado duas vezes, porque o cursor só avança com o ganho já salvo.

Os eventos devem ser processados **em ordem cronológica**: uma fábrica que
termina às 02:00 começa a produzir às 02:00; uma pesquisa que termina às 05:00
só vale a partir daí. Processar "tudo que venceu" de uma vez, sem ordem, pagaria
produção de uma fábrica antes de ela existir.

## O que funciona offline — e o que não funciona

O ponto estrutural do Orbital: **um setor só é simulado enquanto está
carregado**. Não há colônia rodando em fundo. Então "produzir offline" significa
creditar uma estimativa (taxa × tempo) no armazenamento do setor, não simular o setor.

| Sistema | Offline | Observação |
|---|---|---|
| Pesquisa de artefatos | Sim | Já existe: `ExpeditionClock.artifactFinish` é um timestamp |
| Produção/mineração automatizada | Sim | Crédito `taxa × tempo` no armazenamento do setor capturado (fórmula do `Universe`), com teto offline e de capacidade |
| Recuperação de energia | Sim | Idem, se virar recurso persistente global |
| Construção de fábricas | Parcial | Hoje obra é `ConstructBlock.progress` tocada por builder **no setor carregado** — sem setor aberto não há builder trabalhando. Só funciona para construções "de meta" (fora de setor), se existirem |
| Fabricação de naves | Parcial | `UnitFactory` também só anda com o setor aberto; offline seria crédito simplificado, não produção real fila-a-fila |
| Evolução de estruturas | Parcial | Depende de ser processo temporizado persistente, e não ação instantânea |
| Expedições cooperativas | Não | Sessão multiplayer ativa, não binável em timestamp |
| Battle royale / guerras multiplayer | Não | Partida ao vivo, estado efêmero |
| Mercado compartilhado | Não | Economia compartilhada nunca confia no relógio do cliente (abaixo) |

## Teto de produção offline (limite por upgrade)

Sem teto, o jogador é punido por ficar muito tempo fora (perde produção) ou —
pior — um relógio adiantado rende ganho infinito. A solução clássica é uma
tecnologia que aumenta o teto:

| Nível do teto (maior nível de módulo: 1/2/4/6/8/10) | Teto offline |
|---|---|
| 1 | 4 h |
| 2 | 8 h |
| 3 | 12 h |
| 4 | 18 h |
| 5 | 24 h |
| 6 | 48 h |

Valores ilustrativos de balanceamento. O tempo **real** ausente pode ser
mostrado na tela de retorno, mas o **creditado** é sempre
`min(decorrido, teto)`. Isso também limita o estrago de relógio adulterado.
O nível viria de uma tecnologia/módulo já existente na progressão do jogador —
não de um sistema novo paralelo.

## Cuidado com trapaça de relógio

O jogador pode adiantar o relógio do Windows/Android. Sem backend próprio, não
há como impedir isso por completo — só limitar o dano:

- **Modo solo:** aceitar o relógio local, com `lastProcessedAt` como cursor
  anti-repetição e o teto offline como limitador. Adiantou o relógio? Ganha no
  máximo o teto — e perde o tempo "emprestado" quando o relógio voltar (o
  próximo `decorrido` fica negativo e é tratado como 0, sem cobrar nada).
- **Relógio retrocedido:** `decorrido < 0` vira 0. Nunca crédito negativo.
- **Timestamps inválidos/futuros** (save editado, migração): validar contra a
  faixa sã; inválido = ignora o processo, não credita.
- **Multiplayer/economia compartilhada:** nunca aceitar `lastProcessedAt` nem
  ganho calculado pelo cliente. O relógio autoritativo, se um dia existir, é
  do servidor/backend — não presumir que a EOS ofereça um relógio universal
  confiável para toda a economia. Hoje: progressão offline vale só para o
  inventário individual/solo do jogador.

## Tela de retorno

Na abertura do processo, o relatório aguarda a saída da tela de boas-vindas. Produção ou armazenamento cheio com produção potencial aparecem a partir de cinco minutos creditados. Conclusões de pesquisas e módulos aparecem mesmo em ausências menores. Exemplo de retorno:

```
Retorno às colônias
Ausência: 12h 0min   •   Tempo de produção: 4h 0min
Estoques cheios: 1
Lumen #1   •   Cobre   1000/1000
Sem espaço para mais 14300 unidades durante a ausência.
[Ver setor #1 no mapa]
Recursos armazenados
Cobre +100
```

O relatório deriva de uma única passagem de `OfflineStorage.collect`. O total armazenado agrega os setores. A lista de estoques cheios distingue item e setor e ordena pela produção que não coube. O atalho seleciona o primeiro setor no mapa sem executar ações econômicas.

O cursor é atualizado a cada minuto de execução e persistido ao pausar ou sair normalmente. Uma interrupção abrupta pode deixar uma diferença até o último registro salvo. Um recuo do relógio não reduz o cursor. O processamento continua ocorrendo uma vez por processo, sem novo crédito ao apenas voltar do segundo plano.

## Plano de implementação (por fases)

1. **Esqueleto:** ✅ `OfflineProgression` com cursor + teto, processada uma vez
   no primeiro frame da UI. Idempotente: o cursor só avança depois de conceder
   o que venceu.
2. **Primeiro ganho real:** ✅ concluir pesquisas de artefato vencidas
   (`ExpeditionClock`) e upgrades de módulo vencidos (`ModuleLevels`, agora com
   término em wall-clock persistido — antes o timer era transitório e reiniciava
   no reload). ✅ Produção `taxa × tempo` ligada reusando a fórmula do `Universe`
   nos setores capturados (para o armazenamento do próprio setor, com teto de
   capacidade; setores atacados ficam congelados, como num turno normal).
3. **Teto por upgrade:** ✅ nível derivado do maior nível de módulo alcançado
   (limiares 1/2/4/6/8/10 → níveis 1–6), com `offline-cap-level` como piso
   configurável para uma futura tecnologia dedicada.
4. **Tela de retorno:** ✅ diálogo `OfflineReturnDialog` com ausente vs.
   creditado, artefatos, upgrades e itens produzidos por colônia.
5. **Validações:** ✅ relógio retrocedido credita 0, primeira execução não dá
   crédito retroativo (testes em `OfflineProgressionTest`).
6. **(Futuro, opcional)** Construções temporizadas "de meta" fora de setor —
   só se esse tipo de construção existir; não criar um segundo sistema de
   construção só para isso.

Fora de escopo de propósito: servidor dedicado de simulação, engine C++
separada, crédito offline em multiplayer e mercado compartilhado.
