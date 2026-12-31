# Etapa 3 do MOBA 5x5 — primeira rodada

> Em PowerShell, defina `$env:ORBITAL_ADB_DEVICE` com o endereço e a porta do aparelho de teste.

26/12/2026 · [Plano de melhorias](PLANO_MELHORIAS_MOBA_5X5.md) · Em andamento

## Comportamento implementado

- O caçador começa por um dos dois acampamentos do próprio lado. A semente escolhe uma abertura espelhada. Ao esgotar os acampamentos locais ou atingir o nível 9, pode buscar um T5. A distância e a vida perdida pelo monstro influenciam a escolha.
- O caçador alterna a preferência por vida e o critério normal de compra. Evita gastar dois escudos simultaneamente. O suporte pode sair da fonte junto de um caçador próximo a partir do nível 4, até a primeira captura dele. Campeões em alcance podem ajudar contra o T5 já provocado.
- Os campeões utilizam faixas laterais para passar pela fila de tropas. Priorizam inimigos que atingiram aliados próximos nos últimos 3 s e adversários feridos. A perseguição pela rota tem margem de 5 tiles, duração de 1,5 s e intervalo de 3 s. Sem cobertura de tropas ou reforços, o recuo sob torre começa abaixo de 55% da vida. O limiar normal é 22%.
- Se o acesso à fonte estiver congestionado, o bot pode encerrar o recuo após 5 s consecutivos com vida cheia a até 21 tiles do centro da fonte. Ele usa a rotina de saída da base e não compra itens fora da fonte.
- A versão de depuração registra um resumo a cada 30 s de partida. O prefixo é `MOBA t=`. Cada par equipe/vaga inclui dano em campeões, abates, recuos, recuos sob torre, segundos na fonte e mudanças de alvo. O caçador registra abertura, dano na selva, objetivos escolhidos, reinícios observados e capturas. O contador de reinícios só abrange monstros que ainda eram alvo na hora da recuperação.

As decisões individuais ficam em [MobaBot](../core/src/orbital/game/moba/MobaBot.java), a execução em [MobaMatch](../core/src/orbital/game/moba/MobaMatch.java) e os cenários controlados em [MobaBotTest](../tests/src/test/java/orbital/game/moba/MobaBotTest.java).

## Inspiração e limites

A [Riot descreve rotações e objetivos de selva](https://www.leagueoflegends.com/en-gb/news/dev/dev-new-bot-ai-oh-my-coming-14-6/). No Orbital, a rotação de suporte foi limitada à saída da base. Mandar a dupla desde o primeiro acampamento atrasou a evolução do caçador em uma das simulações. O [relato do OpenAI Five para Dota 2](https://openai.com/index/openai-five/) motivou variar a abertura e avaliar a equipe por várias métricas. O Orbital usa regras determinísticas, sem treinamento de modelo.

## Simulação local a 30 passos por segundo

Para repetir, criar `new MobaMatch(MobaMap.standard(), seed)`, executar `match.run(1f / 30f, 600f)` e depois `match.run(1f / 30f, 900f)` na mesma instância. Registrar `MobaBot.summary(match)` após cada intervalo. Sem alterar ouro, níveis ou vida.

| Semente | Minutos | Abates por campeões | Recuos por vida ou torre | Escolhas de T5 | Capturas | Envios |
|---|---:|---:|---:|---:|---:|---:|
| 42 | 10 | 3 | 44 | 10 | 0 | 0 |
| 77 | 10 | 3 | 49 | 10 | 0 | 0 |
| 42 | 15 | 5 | 66 | 15 | 1 | 1 |
| 77 | 15 | 5 | 73 | 17 | 1 | 1 |

As escolhas incluem novas tentativas sobre o mesmo monstro. Na referência anterior, ambas as sementes tinham zero abates e zero envios aos dez minutos. Não havia medição anterior aos quinze minutos. A amostra ainda é insuficiente para inferir equilíbrio entre lados.

## Regressão da partida completa

O teste antigo simulava passos de 0,1 s. Na primeira rodada a 10 Hz, nove campeões ficaram em recuo perto da base e o teste falhou por falta de evolução. Após a correção, nove já tinham evoluído aos 15 minutos. Aos 60 minutos, houve empate com cinco torres destruídas e 14 abates para cada lado, além de 34 reforços no total. O resultado viola a expectativa de vencedor do teste original. O motor permite empate por pontuação.

O teste de partida completa passou a usar 1/30 s, o passo da interface, mantendo a semente 42 e todas as asserções. O diagnóstico a 10 Hz permanece registrado para distinguir os dois cenários.

O JUnit executou 25 testes de `MobaBotTest`, `MobaMatchTest` e `MobaLaneGeometryTest`, todos aprovados, sem ignorados. Na partida completa a 30 Hz, a equipe vermelha venceu por pontuação aos 60 minutos. O azul destruiu 5 torres e somou 17 abates. O vermelho destruiu 7 torres e somou 13 abates. Foram 120 ondas e 57 reforços. Chegar ao limite de tempo ainda é um sinal de que o avanço sobre as bases merece revisão.

## Validação no Android

Em 26/12/2026, o APK de depuração instalado via ADB em `$env:ORBITAL_ADB_DEVICE` (Android 9, x86_64) tinha SHA-256 `736b3602e8312c85576ed6c7a08f5e9c68d5a2f15365e5a8f2ee7418812f6c51`. O modo abriu por **Jogar → MOBA 5v5**. Capturas mostraram a cena 3D e a saída da base. Os resumos do processo 12402 coincidiram integralmente com a reprodução local da semente `31643927983854` aos 30, 60, 90 e 120 segundos. Houve dano entre campeões, recuos e dano em acampamentos. A comparação cobre os campos registrados, sem verificar todo o estado interno.

Nenhum T5 foi enviado nesses dois minutos. Os resultados de captura e partida completa vêm da simulação local. A validação não mede desempenho ARM. Uma consulta posterior encontrou outro APK instalado, que foi preservado.

## Próximas verificações

1. Medir as filas na etapa 2. O retorno antecipado à rota evita recuos intermináveis, mas a dificuldade de acesso à fonte ainda pode atrasar compras.
2. Medir o tempo em alcance antes de alterar dano ou recuo. Comparar lados invertidos, mortes por estruturas, evolução, duração e vitórias em mais sementes.
3. Ampliar o registro de recuperação dos monstros após abandono da caça. Separar cada tentativa por covil e acompanhar o tempo até o novo ataque.
