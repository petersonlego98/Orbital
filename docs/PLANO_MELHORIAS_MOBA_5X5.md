# Plano de melhorias do MOBA 5x5

**29/12/2026 · Implementação e validação em andamento**

O primeiro marco é jogar uma partida local no Android controlando um campeão com nove bots. Antes de ajustar dano ou reduzir ondas, precisamos descobrir por que as tropas se acumulam e por que os campeões quase não se enfrentam. A partida online vem depois da validação local.

Referências — [relatório do modo, seções 6 e 7](RELATORIO_MODO_MOBA.md) e [requisitos visuais R1 a R6](REQUISITOS_CENA_MOBA_3D.md). Preservar o mapa de 288×288, a formação em fila, as colisões, as armas e a identidade visual do Orbital.

## Evidência inicial

Quatro simulações locais de dez minutos com classes já compiladas. As sementes 42 e 77 produziram os mesmos indicadores em cada frequência.

| Passos por segundo | Tropas vivas aos 2, 4, 6, 8 e 10 min | Torres perdidas azul / vermelho | Abates de campeões | Reforços T5 enviados |
|---|---|---|---|---|
| 30, usado pela tela | 130, 235, 293, 307, 313 | 1 / 1 | 0 | 0 |
| 10, usado pelo teste completo | 116, 167, 215, 284, 335 | 0 / 3 | 0 | 0 |

Os dados mostram que o passo altera o resultado. Ainda não sabemos se há crescimento contínuo, vantagem de lado ou queda de FPS no Android. A execução até o final foi interrompida. O Gradle falhou na limpeza de saídas de `:core:compileJava` antes dos testes. Reproduzir com uma compilação atual antes de usar esses números para aprovar mudanças.

## Ordem de execução

| Etapa | Prioridade | Entrega | Depende de |
|---|---|---|---|
| 1 | P0 | Simulação reproduzível e métricas | — |
| 2 | P0 | Rotas e combate com custo medido | 1 |
| 3 | P1 | Bots e selva com decisões variadas | 1 e 2 |
| 4 | P1 | Um jogador e nove bots | 1 |
| 5 | P1 | Partida local completa no Android | 2, 3 e 4 |
| 6 | P2 | Partida online via EOS | 5 |

A etapa 4 pode avançar em paralelo com as etapas 2 e 3. Marcar cada item somente quando houver evidência no registro ao final.

## 1. Reproduzir a partida da tela

- [x] Isolar as saídas do Gradle e executar `MobaMatchTest`, `MobaLaneGeometryTest`, `MobaRuntimeTest` e `MobaRenderMathTest`. Conferir os relatórios XML e registrar falhas e testes ignorados.
- [x] Compartilhar o passo de 1/30 s entre [MobaDialog](../core/src/orbital/ui/dialogs/MobaDialog.java), [MobaRuntime](../core/src/orbital/game/moba/MobaRuntime.java) e o teste completo. Manter 10 Hz apenas como comparação diagnóstica.
- [x] Criar um executor de testes separado que registre a cada dois minutos tropas vivas e em fila por rota, mortes, torres, níveis, compras, capturas e envios T5. Registrar o instante do primeiro combate, abate e objetivo.
- [x] Executar duas vezes cada semente 42 e 77 até a queda do Núcleo após destruir todas as nove torres adversárias. Sem limite de tempo ou vitória por pontos.

**Aceite.** A mesma versão, semente e sequência de comandos repetem o estado por intervalo e o resultado final. A pausa interrompe o relógio e o reinício limpa a partida anterior.

## 2. Diagnosticar o acúmulo e reduzir o custo

**Correção das filas nas torres aliadas.** A primeira onda continua aos 5 s e as próximas a cada 30 s. [MobaMinionRoute](../core/src/orbital/game/moba/MobaMinionRoute.java) orienta a coluna antes do contato com torres e inibidores aliados. No início do próximo intervalo, a parcela da onda anterior que não conseguiu nascer expira. Os minions já em campo permanecem na partida.

Na semente 42 a 30 Hz, o total de minions vivos no minuto 4 caiu de 197 para 89. No minuto 10 havia 84 na semente 42 e 81 na 77. A cada 10 s foram contados minions sem alvo a menos de 12 tiles de uma torre aliada que avançaram no máximo 0,1 tile desde a amostra anterior. Houve esperas de até seis unidades por amostra, sem repetição em amostras consecutivas. São medições locais de simulação. [MobaWaveTest](../tests/src/test/java/orbital/game/moba/MobaWaveTest.java) cobre saída bloqueada e passagem pelas estruturas da base.

- [ ] Medir tempo por atualização, buscas de alvo, colisões, projéteis e memória. Separar o custo da simulação do desenho 3D. Comparar os minutos 2 e 10 e o pico da partida.
- [ ] Registrar onde as tropas param e por quanto tempo. Distinguir fila de saída, espera atrás de aliados, bloqueio em curvas e combate prolongado. Comparar nascimentos e mortes por onda.
- [x] Se a varredura de todas as tropas em `thinkMinion` dominar o custo, testar um índice por rota e proximidade. Preservar alcance, prioridade e desempate por ordem estável. Medir antes de adicionar outras otimizações.
- [ ] Ajustar formação, intervalos ou resistência somente após identificar a causa. Alterar uma variável por rodada e repetir os mesmos cenários.

**Aceite.** Uma otimização sem mudança de regras preserva os resultados da etapa 1 e reduz o tempo de atualização no percentil 95 sob a mesma carga. Cobrir curvas, encontro frontal, cerco, fila de saída e retomada após destruição de torre. Nenhuma tropa pode atravessar estruturas ou ficar presa após a liberação do caminho.

## 3. Melhorar decisões dos bots e objetivos da selva

**Em andamento em 26/12/2026.** A pedido do responsável pelo projeto, esta etapa começou antes da conclusão das etapas 1 e 2. Ver [resultados e pendências da primeira rodada](MOBA_IA_ETAPA_3.md).

- [x] Registrar recuos por vida e por torre, mudanças de alvo, tempo na fonte e dano entre campeões. O combate foi confirmado na simulação e no ADB sem ajustar os valores de dano das armas.
- [x] Testar perseguição com limite de distância, recuo sob torre, assistência a aliado e retorno à rota. Comparar composições espelhadas e inverter os lados para detectar viés de ordem.
- [x] Acompanhar separadamente a escolha do acampamento, dano, recuperação do monstro, captura T5 e envio à rota. Testar disputa entre equipes e impedir envio duplicado.
- [x] Usar a semente para escolher o primeiro acampamento em lados espelhados. As sementes 42 e 77 produzem aberturas distintas. A repetição foi verificada nos primeiros 35 segundos.

**Aceite.** Cenários controlados demonstram combate, retirada, retorno, captura e envio. Sementes distintas permitem decisões diferentes e repetir a mesma semente reproduz a partida. Comparar duração, abates, objetivos e vitórias por lado antes e depois. Definir metas de ritmo com base nessas medições.

## 4. Controlar um campeão

- [x] Separar comandos, controle humano e decisões dos bots em arquivos próprios. Manter as regras no motor. Associar o controle a cada campeão, pois desligar `botsEnabled` globalmente também paralisa os aliados e adversários.
- [x] Permitir escolher um dos cinco campeões e preencher os demais lugares com bots. Manter a opção de observar a partida automática.
- [x] Implementar movimento, alvo, ataque, habilidades, evolução, compra na fonte e escolha da rota de reforço. Reutilizar `castAbility`, `spendSkillPoint`, `buyItem` e `deployReinforcement`.
- [x] Validar comandos no motor e impedir compras, evolução ou envio automático em nome do jogador sem configuração explícita.

**Aceite.** O jogador controla apenas seu campeão. Os outros nove continuam ativos. Testar morte, reaparecimento, alvo eliminado, habilidade em recarga, ouro insuficiente e compra fora da fonte.

## 5. Validar a experiência Android

- [ ] Conferir o acesso pelo menu móvel. Prototipar joystick, ataque, mira, cancelamento, habilidades com recarga, loja, minimapa e câmera com recentralização.
- [ ] Separar gestos de câmera e comandos de combate. Testar movimento e mira simultâneos, telas estreitas, recortes, pausa, segundo plano e retorno.
- [ ] Revisar R1 a R6 no aparelho. Medir tempo de quadro, memória e aquecimento em combate com muitas tropas. Registrar aparelho, resolução, versão e configuração gráfica.

**Aceite proposto.** Completar uma partida local, reiniciar e voltar ao menu sem controles presos ou duplicação de entidades. Como meta inicial, medir se 95% dos quadros ficam em até 33,3 ms no aparelho de referência. Confirmar o aparelho e a meta antes de aprovar a versão.

## 6. Integrar o multiplayer EOS

- [x] Revisar o fluxo existente de salas, equipes e reconexão do Orbital. Definir quem mantém o estado oficial e o que ocorre quando o anfitrião sai.
- [ ] Associar cada participante a uma vaga. Sincronizar escolhas, início, comandos, estado da partida e resultado. Validar autoria, ordem e duplicação dos comandos.
- [ ] Testar primeiro dois clientes com oito bots e depois dez clientes. Simular atraso, perda de conexão, retorno e encerramento. Registrar divergências de vida, ouro, estruturas, reforços e vencedor.

**Aceite.** Todos os clientes convergem para o mesmo resultado. Uma reconexão recupera o campeão correto sem duplicar recompensas ou comandos. Registrar separadamente testes locais e partidas reais pela internet.

## Decisões de produto e pontos pendentes

| Antes da etapa | Decisão |
|---|---|
| 3 | Sem cronômetro de encerramento. As nove torres protegem o Núcleo. Derrubar o Núcleo vence. Avaliar frequência dos confrontos e peso dos T5. |
| 4 | Escolha livre, joystick e mira manual. Compras, evolução e envio T5 manuais. |
| 5 | Aparelho de referência, meta de FPS e regras de visibilidade do minimapa |
| 6 | O dono da sala valida comandos. Transferir a partida a outro jogador quando ele sair. Validar reconexão. |

Classificação, histórico e cosméticos ficam para avaliação após a validação online.

## Registro de validação

Adicionar uma linha por execução relevante. Vincular relatórios, medições e capturas quando disponíveis.

| Data | Etapa | Versão e ambiente | Cenário | Resultado e pendência |
|---|---|---|---|---|
| 26/12/2026 | Diagnóstico | Classes locais, sem revisão confirmada | 42 e 77, 10 e 30 Hz | Quatro amostras de 10 min. Repetir após compilação limpa. |
| 26/12/2026 | 3 | JUnit local | 25 testes e partida completa a 30 Hz | 25 aprovados. Vitória vermelha por pontuação. O diagnóstico separado a 10 Hz empatou. |
| 26/12/2026 | 3 | Android 9 x86_64 via ADB | 2 minutos, semente 31643927983854 | Quatro resumos idênticos à reprodução local. Acompanhar T5 e fim da partida no dispositivo em rodada futura. |
| 26/12/2026 | 2 | JUnit local e motor isolado via ADB | Saída bloqueada, torres e ondas | 27 testes locais aprovados. Android liberou 7 unidades após duas ondas bloqueadas. Com bots e semente 42, os totais de 68, 93, 105 e 89 nos minutos 1 a 4 coincidiram com os locais. APK instalado preservado. |
| 27/12/2026 | 1 e 4 | Gradle isolado, sete relatórios XML | Simulação, controle e desenho | 44 aprovados, sem falhas, erros ou ignorados. Antes da inclusão do índice por rota e da rede. |
| 27/12/2026 | 1 a 3 | [MobaReplay](../tests/src/test/java/orbital/game/moba/MobaReplay.java), 30 Hz | Duas execuções por semente antes e depois do índice | Azul venceu pelo Núcleo aos 53min35s (42) e 30min55s (77). CSV idêntico por semente. O limite do executor só detecta travamentos. |

Na primeira tentativa com a regra das nove torres, a semente 42 passou de 64 minutos com tropas perto do Núcleo protegido. Agora, ao atravessar uma rota já limpa, os atacantes se dirigem às torres restantes. O perfil JFR anterior à otimização apontou 31,42% das amostras em `StrictMath.hypot` e 23,73% na colisão `solid`. O índice agrupa candidatos por rota e equipe mantendo a ordem de inserção. Os tempos de partida são simulados e não medem FPS.


### Perfil da simulação e testes de rede de 27/12

Cada célula registra o intervalo entre duas repetições do p95, em milissegundos por atualização. Pico significa o maior p95 entre janelas de dois minutos. A máquina também executava outras tarefas. A queda observada justifica manter o índice, mas não estima o ganho no celular.

| Semente e versão | Minuto 2 | Minuto 10 | Pico |
|---|---|---|---|
| 42 antes | 0,56–1,20 | 1,18–1,38 | 4,53–13,06 |
| 42 depois | 0,32–0,57 | 0,48–0,66 | 2,69–3,59 |
| 77 antes | 0,69–1,17 | 0,97–2,37 | 4,25–4,32 |
| 77 depois | 0,25–0,27 | 0,34–0,40 | 0,68–0,92 |

O maior uso de heap amostrado depois da alteração foi de 164,1 MB. [MobaBotTest](../tests/src/test/java/orbital/game/moba/MobaBotTest.java) inverte o lado vencedor de uma disputa com campeões espelhados e verifica dano, recuperação aos cinco segundos, captura única e envio à rota inferior. As duas partidas completas favoreceram o azul. A amostra ainda não permite concluir se há viés de lado.

[MobaRoomTest](../tests/src/test/java/orbital/game/moba/MobaRoomTest.java) usa o protocolo de produção com entrega em memória. Com dois participantes e oito bots, atrasa e duplica entrada, descarta uma publicação e reconecta a vaga. Com dez participantes, remove o dono no passo 30 e confirma avanço no passo 31. Foram aprovados 18 testes focados incluindo esses cenários. Os testes comparam histórico, posição, vida, ouro, torres, reservas T5 e o campo de vencedor enquanto a partida ainda está em curso.

A sala distribui as vagas por identificador alternando equipes e completa com bots. O anfitrião ordena entradas. O sucessor retoma o último histórico recebido e pode perder entradas ainda não publicadas pelo anterior. O retorno à vaga depende de usar o mesmo identificador. A escolha de vaga e o resultado final foram testados localmente em 29/12. Faltam medir a recuperação de históricos longos e validar a transferência EOS entre dispositivos reais.

### 29/12/2026 · Fontes, controles e sala

- O intervalo de 3 unidades entre vagas sobrepunha Vanquish e Arkyid (raios somados de 3,1875). O caçador ficou preso durante 60 s com o jogador imóvel. Com intervalo de 4, as dez posições padrão estão livres e os nove bots estavam fora da fonte aos 15 s.
- Ataque e Q usam mira automática sem seleção. Uma seleção explícita inválida não redireciona o golpe. O teste de captura calcula o dano letal pela vida máxima de cada T5.
- A sala valida o lote inteiro antes de registrar comandos. Um pacote truncado seguido de retransmissão não deixou entradas parciais. A reserva de vagas, a disputa pela mesma vaga e a migração com dez participantes foram verificadas em memória.
- Java 21, execução direta de 21 testes curtos e do teste longo de MobaRoomTest (propriedade de JVM moba.full=true). Dois clientes e oito bots, semente 42, chegaram à vitória azul no passo 20.432. Após descarte da primeira publicação final e retransmissão, os clientes concordaram sobre histórico, passo, vencedor, torres, reservas, posições, vida e ouro. O cliente confirmou a queda do Núcleo e rejeitou movimento posterior.
- Duas execuções por semente (42 e 77) com dez bots produziram CSVs idênticos por semente até 600 s. Na 42, a rota 0 ainda tinha 88 tropas azuis e 50 vermelhas. Investigar a concentração e repetir os replays completos após a mudança das fontes.
- A tarefa Gradle :core:kaptKotlin falhou ao limpar saídas. MobaMatchTest ainda referencia campos antigos como c.def.hp. A execução direta excluiu essa classe, MobaMode e MobaRuntime. Sem aparelho ADB conectado ou validação EOS real.

### 29/12/2026 · Fluxo das ondas e recuperação da sala

O reforço T5 tinha dois campos de rota. O combate lia a escolha do jogador e o movimento usava a rota 0. Agora a mesma rota determina nascimento, deslocamento e busca de alvos. O teste cobre as três pistas nos dois sentidos. Tropas comuns podem contornar campeões e reforços aliados com colisão ativa. A fila entre tropas comuns continua, pois permitir ultrapassar uma tropa atirando aumentou as esperas na semente 77. Os monstros dos acampamentos também ganharam espaço para nascer sem sobreposição.

A correção da rota isolada ainda deixou 178 tropas de uma equipe na mesma pista na semente 77. A ultrapassagem reduziu parte das filas, mas ainda havia 121 aos 14 minutos. A regra adicional em MobaLaneCapacity calcula quantas ondas cabem no tempo de travessia da pista pela primeira unidade, com oito vagas por onda. A capacidade atual é de 40 por equipe em cada lateral e 32 no meio. Se a próxima onda completa não couber, aquela equipe pula a saída nessa pista e reavalia no próximo ciclo. Não se removem unidades vivas nem se acumulam ondas para despachar depois. Essa regra altera o fluxo de ouro e experiência e merece acompanhamento em partidas humanas.

| Semente | Rota 0 antes, aos 10 min | Rota 0 depois, aos 10 min | Máximo por equipe e rota amostrado a cada segundo até 10 min | Resultado |
|---|---|---|---|---|
| 42 | 138 | 45 | 38 | Azul, 22 min 38 s |
| 77 | 187 | Partida encerrada | 33 | Vermelho, 6 min 54 s |

MobaReplay executou cada semente duas vezes a 30 Hz até a queda do Núcleo. Os CSVs foram idênticos por semente. MobaTraffic registrou até 73 e 69 projéteis simultâneos. A semente 42 ainda teve até 278 s de imobilidade perto de aliados no meio, atrás de um Stell que continuava atirando. Na 77 foram até 88 s perto de aliados ou da curva. A capacidade limita o crescimento da fila, mas não elimina todas as esperas.

Na simulação sem desenho, o p95 por passo no segundo minuto variou de 0,73 a 2,68 ms na 42 e de 1,03 a 1,10 ms na 77. No décimo minuto da 42 ficou entre 1,05 e 1,41 ms. Pico de heap amostrado de 149,4 MB. As execuções coincidiram com compilação local.

O Gradle com saídas isoladas compilou o projeto e executou 50 testes, com uma falha na comparação entre vida base e vida escalada do Stell. Após corrigir a comparação, os nove testes de MobaRuntimeTest passaram no JUnit com as dependências do Gradle. A partida com dois clientes e oito bots terminou no passo 34.317, com vitória azul. A reconexão recuperou 3.601 comandos em 161 publicações com perdas e duplicações, equivalentes a 16,1 s na cadência de publicação da sala com anfitrião parado. Transporte em memória, sem medição de latência EOS real.

### 29/12/2026 · Android 14 emulado

Compilação debug x86_64 isolada, sem minificação e com bibliotecas nativas já compiladas. No AVD Orbital_Validation com SwiftShader e resolução de teste 1600 × 720, o caminho Play → MOBA 5v5 → Vanquish abriu a partida. O joystick moveu o tanque, a loja exibiu 0/6 equipamentos, o minimapa deslocou a câmera e tocar no retrato do campeão voltou a centralizá-la. Pausa aos 6 s, ida ao início do Android e retorno preservaram o relógio. Após retomar, o relógio avançou. A câmera junto à fonte mostrou áreas pretas fora do mapa. Não foram verificados compra, mira simultânea ao movimento, recortes, desempenho térmico, combate em aparelho físico ou sessão EOS real.
