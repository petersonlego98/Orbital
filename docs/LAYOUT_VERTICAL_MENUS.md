# Layout vertical dos menus do HUD compacto

Data: 29/11/2026

Este documento registra a organização vertical usada nos menus construídos para o HUD compacto
do Android (Novidades, catálogo de construções e Battle Royale Multiplayer). O objetivo é evitar
que rótulos e botões ultrapassem a largura da tela e que o conteúdo fique sobreposto.

## 1. Princípio geral

Os menus são `BaseDialog` com `setFillParent(true)`. Isso significa que o diálogo ocupa o palco
inteiro — não existe "clique fora" no sentido de `Dialog` modal. O fechamento é feito sempre pelo
**X no cabeçalho** e por `addCloseListener()` (Escape / botão físico de voltar). O rodapé fica
**vazio**: sem botões Voltar/X embaixo.

A sequência vertical é sempre a mesma:

1. cabeçalho com X (e, quando necessário, um botão de ação no lado direito);
2. uma linha por bloco de informação — rótulo com `growX()` e `wrap()`;
3. grades com número fixo de colunas, calculadas para caber na largura do celular;
4. opções com texto longo uma por linha;
5. botão de confirmação centralizado, no final;
6. `addCloseListener()`.

Os menus de catálogo e de pré-partida aplicam o estado de seleção no clique e no momento da
montagem, sem `button.update(...)` — isso eliminou o tremor da rolagem. A barra de filtros do menu
de encaixes (`TurretLoadoutDialog`) é a exceção: usa `button.update(...)` apenas para manter o botão
de filtro marcado.

## 2. Regras de largura

- Larguras são em **unidades de UI**; pixels de tela precisam ser divididos por `Scl.scl(1f)`.
- Um rótulo dentro de uma `Table` herda a largura da coluna. Por isso o rótulo abaixo de um ícone
  precisa de largura explícita (ex.: `width(122f)`), senão ele quebra no meio da palavra.
- Grades de filtro usam **3 colunas** quando o card precisa de 130f; grades de construção usam
  `TestFeaturesCatalogDialog.catalogGridLayout(...)` com folga de scrollbar `0f` quando a barra
  visual foi removida.
- Texto de categoria em uma linha só: `fontScale(0.6f)` sem `wrap()`. A exceção é
  "Entrada/Saída", que troca `/` por quebra explícita (`\n`) e ocupa duas linhas.
- Nomes de blocos: `fontScale(0.6f)`, `wrap()` com altura fixa de 30f (até duas linhas).

## 3. Onde o padrão é aplicado

| Menu | Arquivo | Observações |
|---|---|---|
| Catálogo de construções | `core/src/orbital/ui/dialogs/BuildCatalogDialog.java` | filtros em 3 colunas; cards com moldura `border(Color)`; barra de rolagem sem desenho; grid de 4 colunas |
| Battle Royale Multiplayer (pré-partida) | `core/src/orbital/ui/dialogs/BattleRoyalePreSetupDialog.java` | seletor 1x1–8x8 em 4 colunas; opções bots/esperar uma por linha; confirmação no fim |
| Menu de encaixes da unidade | `core/src/orbital/ui/dialogs/TurretLoadoutDialog.java` | X no cabeçalho, rodapé vazio |
| Evolução das construções | `core/src/orbital/ui/dialogs/BuildingEvolutionDialog.java` | lista → detalhe no padrão do menu de módulos (painel escuro, molduras cyan, card e caixa de evolução inteiros clicáveis); cabeçalho com voltar/fechar |

## 4. Battle Royale Multiplayer — organização específica

O diálogo de pré-partida foi reorganizado verticalmente depois que a primeira versão estourou a
largura da tela:

```
[ título do diálogo (BaseDialog) + X no cabeçalho ]
[ Jogadores                                      ]
[ 1x1  2x2  3x3  4x4                             ]
[ 5x5  6x6  7x7  8x8                             ]
[ Preencher vagas com bots                       ]
[ Esperar jogadores reais                        ]
[               Continuar                       ]
```

Cada número representa **um jogador**, não um time. A escolha é aplicada por
`BattleRoyaleMode.setPlayers(n)` antes de `start()`. A opção bots/esperar define
`BattleRoyaleMode.fillWithBots`.

## 5. Testes que fixam o contrato

- `BuildMenuPreferenceTest` — fonte do catálogo de construções: X no cabeçalho, sem botões no
  rodapé, filtro real por categoria, nomes, quebra de Entrada/Saída, scrollbar oculta e largura
  do rótulo dos filtros.
- `CompactHudButtonsTest` — nomes estáveis, tamanho do botão Mover e destaque dos botões de canto.
- `BattleRoyaleModeTest` — contagem de jogadores configurável de 1 a 8, um casco por jogador,
  layout de regiões suficiente e padrão de fechamento do diálogo de pré-partida.

## 6. Problemas evitados

- rótulo de categoria partindo a última letra ("Produç/ão", "Unidad/es");
- nome de bloco partindo no meio da palavra ("Redirecionado/r");
- sobreposição do campo de busca com otopo do painel;
- barra de rolagem visível ocupando espaço útil;
- tremor da grade causado por checagens repetidas a cada frame.
