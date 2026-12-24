# Orbital — Plano de produto e execução em 90 dias

**Objetivo proposto** — Fazer o jogador sair de uma fábrica em Quatia e construir uma civilização em que cada colônia tenha uma função econômica e dependa das rotas criadas por ele.

O ciclo principal é explorar, extrair, automatizar, transportar, pesquisar e descobrir novos destinos. Construção, exploração, logística, evolução e cooperação orientam as prioridades.

Este documento organiza o [plano de experiência B1–B7](PLANO_ETAPAS_EXPERIENCIA_JOGO.md) em entregas para um desenvolvedor solo. As decisões de produto, preços e metas abaixo são propostas. A revisão foi estática, sem execução do jogo, medições em aparelhos, acesso ao Play Console ou confirmação de serviços em produção.

## Como acompanhar

- [x] Implementação identificada no código. A validação operacional é acompanhada separadamente.
- [ ] Trabalho pendente ou validação ainda sem evidência. Uma caixa aberta não significa que todo o sistema esteja ausente.

**P0** protege o progresso e permite medir a experiência. **P1** consolida o ciclo principal. **P2** depende dos resultados anteriores. **P3** fica fora do compromisso de 90 dias.

Ao fechar uma tarefa, registrar a evidência, a versão e a data no histórico ao final. Se faltar tempo, preservar P0 e reduzir primeiro as entregas P2.

## 1. Inventário de implementação

| Área | Estado | Evidência e limite atual |
|---|---|---|
| Entrada no jogo | Implementada e testada em x86_64 | [MenuTutorial](../core/src/orbital/ui/MenuTutorial.java) prioriza o Mapa Estelar para novos jogadores. [StarMapTutorial](../core/src/orbital/ui/StarMapTutorial.java) conduz o pouso em Quatia. |
| Construções | Implementado | [BuildingLevels](../core/src/orbital/game/BuildingLevels.java) define 100 níveis, custos, atributos e duração. [CampaignConstruction](../core/src/orbital/game/CampaignConstruction.java) controla acesso na campanha. |
| Descobertas | Implementado | [LaunchPadProgression](../core/src/orbital/game/LaunchPadProgression.java) libera Krios-0, Lumen no nível 2, Gargantua no 3 e destinos do atlas a partir do 4. |
| Frete | Parcial | [FreightNetwork](../core/src/orbital/game/FreightNetwork.java) calcula duração e combustível pela rota e pela carga efetiva. Uma viagem ativa por origem, sem envio nesse fluxo com rede ativa. [FreightTrip](../core/src/orbital/game/FreightTrip.java) limita a carga a 1.000 e respeita reserva e espaço. |
| Estoques | Implementado | [GlobalInventory](../core/src/orbital/game/GlobalInventory.java) persiste separadamente dos setores. Falta validar a função econômica de cada estoque. |
| Expedições B1 | Implementado | [ExpeditionClock](../core/src/orbital/game/ExpeditionClock.java) usa 30 minutos por padrão em Gier. O prazo continua com o jogo fechado. [ExpeditionDialog](../core/src/orbital/ui/dialogs/ExpeditionDialog.java) reúne carga, artefatos e pesquisa. |
| Retorno B3 | Implementado | [OfflineProgression](../core/src/orbital/game/OfflineProgression.java) usa limites de 4, 8, 12, 18, 24 e 48 h. [OfflineReturnDialog](../core/src/orbital/ui/dialogs/OfflineReturnDialog.java) já mostra tempo creditado, produção, artefatos e módulos. |
| Nuvem e social | A validar | [CampaignSync](../android/src/orbital/android/CampaignSync.java) trata conflitos. [PlayGamesService](../android/src/orbital/android/PlayGamesService.java) contém envio de vitórias. Funcionamento entre contas e dispositivos ainda precisa de evidência. |
| Visual e áudio | Implementado | [VoyageScene](../core/src/orbital/graphics/g3d/VoyageScene.java), [FreightView](../core/src/orbital/ui/dialogs/FreightView.java) e [músicas de 30 s](LYRIA_LOOPS.md) permitem evoluir a apresentação existente. |
| Compras | Parcial | Prévia gratuita e testes locais do backend. Google Play Billing apenas no [APK isolado de teste](../android/build.gradle), sem venda ativa. |

## 2. Dez prioridades

Estimativas em dias úteis para uma primeira versão. O total de 42–76 dias úteis pode ultrapassar a capacidade de 90 dias corridos. A loja é condicional.

| Ordem | Prioridade e entrega | Impacto | Esforço | Risco | Indicador | Dependência |
|---|---|---|---|---|---|---|
| 1 | P0 · Medir o funil | Alto | 2–4 | Baixo | D1, D7, D30 | Privacidade |
| 2 | P0 · Primeira sessão | Alto | 5–8 | Médio | Primeira automação | Tutorial e métricas |
| 3 | P0 · Saves e entregas | Alto | 6–12 | Alto | Perdas e duplicações | Setores, inventário e nuvem |
| 4 | P1 · Retorno offline | Alto | 2–4 | Baixo | D1, próxima ação | Relatório existente |
| 5 | P1 · Interface do frete | Alto | 3–6 | Baixo | Entregas concluídas | Motivos de bloqueio |
| 6 | P1 · Distância e combustível | Alto | 6–10 | Alto | Reutilização de rotas | Estoques e recuperação |
| 7 | P1 · Marcos e evolução em lote | Alto | 4–7 | Médio | D7, abandono por nível | Curvas e custos |
| 8 | P1 · Contratos | Alto | 4–7 | Médio | D7 e D30 | Frete estável |
| 9 | P0 · Estabilidade Android | Alto | 3–6 | Médio | Travamentos e quadros | Cenários reproduzíveis |
| 10 | P2 · Pacote fundador | Médio | 7–12 | Alto | Conversão e restauração | Billing e backend |

## 3. Etapa 1 — Dias 1 a 30 · Entender e proteger a primeira sessão

### Especificações técnicas propostas — prioridades 1 a 3

Os caminhos abaixo são relativos a `core/src/orbital/`, salvo indicação de outro módulo. A execução dos testes está registrada no histórico.

#### 1 · Medir o funil

- **Arquivos.** [ClientLauncher](../core/src/orbital/ClientLauncher.java) inicia e retoma a observação. [FunnelTracker](../core/src/orbital/game/metrics/FunnelTracker.java) conecta os eventos de [EventType](../core/src/orbital/game/EventType.java) ao [CampaignFunnel](../core/src/orbital/game/metrics/CampaignFunnel.java). [FunnelStore](../core/src/orbital/game/metrics/FunnelStore.java) grava um relatório separado da campanha.
- **Comportamento.** Registrar início e fim do tutorial, primeira produção automática, primeiro envio e primeira entrega efetiva. Separar campanhas novas de restauradas. Para D1, D7 e D30, contar uma abertura por instalação e dia UTC desde a primeira sessão. Começar com relatório local de teste. A medição populacional depende de coleta autorizada e agregação.
- **Teste.** Em um novo `CampaignFunnelTest.java`, repetir eventos, reabrir o jogo e simular os dias 0, 1, 7 e 30. Esperar um registro por marco e um retorno por dia. Uma entrega bloqueada não conta como concluída. Desativar a coleta deve impedir novas gravações sem afetar a partida.
- **Economia.** Somente leitura. Comparar a mesma sequência com coleta ligada e desligada. Estoques, custos, tempos e desbloqueios devem coincidir.

##### Como ler o relatório local

1. Ativar **Métricas locais da campanha** nas configurações de jogo. A opção começa desligada. Abrir a opção de mesmo nome em Dados para consultar o relatório.
2. D0 corresponde ao primeiro dia observado com a opção ativa. Uma abertura ou retomada registra o primeiro horário de cada dia UTC até D30. D1, D7 e D30 são dias exatos, sem preencher ausências. A ativação tardia não reconstrói a data de instalação.
3. `startUtcDay` conta dias desde 01/01/1970 UTC. Os demais horários são milissegundos desde essa data. `new` indica ausência de base em Quatia no início da observação e `existing` indica base presente. Uma restauração de setor observada muda os próximos marcos para `restored`, sem reiniciar D0. Restaurações anteriores à ativação não são identificáveis por esse sinal.
4. Cada marco conserva o primeiro horário por grupo. O tutorial é o guia do Mapa Estelar. Extração inclui mineração da nave e produção de brocas. Automação inclui o crédito direto da mineração da nave e a entrada por broca ou distribuição. Os níveis medidos são 5, 10, 25, 50, 75 e 100.
5. Desativar interrompe as gravações e preserva `local-funnel.properties` na pasta de dados. O arquivo fica até a remoção dos dados locais. Não há envio de telemetria, nomes, chat ou conteúdo de saves. Resultados individuais não estimam retenção populacional.

#### 2 · Primeira sessão em Quatia

- **Arquivos.** [MenuTutorial](../core/src/orbital/ui/MenuTutorial.java) prioriza o Mapa Estelar. [StarMapTutorial](../core/src/orbital/ui/StarMapTutorial.java) mantém o guia de pouso. [QuatiaMilestones](../core/src/orbital/ui/QuatiaMilestones.java) acompanha extração e entrega para [HintsFragment](../core/src/orbital/ui/fragments/HintsFragment.java). Testes em [CampaignTutorialTest](../tests/src/test/java/CampaignTutorialTest.java) e [QuatiaMilestonesTest](../tests/src/test/java/QuatiaMilestonesTest.java).
- **Comportamento.** Propor o Mapa Estelar primeiro para quem ainda não tem base em Quatia. Manter Battle Royale acessível e permitir pular ou retomar. Considerar automação concluída quando um recurso extraído chegar ao núcleo por transporte automático. Usar essa entrega local como introdução, separada do primeiro frete orbital.
- **Teste.** Cobrir instalação limpa, tutorial pulado, reinício entre etapas e campanha com base existente. Coleta manual não deve concluir a automação. Em teste de uso sem ajuda, medir a primeira automação até 5 min e a apresentação do próximo objetivo até 10 min.
- **Economia.** Usar produção e custos normais. Conferir que o recurso entra uma única vez no núcleo, sem crédito global adicional. Pular ou repetir o tutorial não concede itens, planetas ou acesso antecipado ao frete.

#### 3 · Integridade dos saves e das entregas

- **Arquivos.** [FreightNetwork](../core/src/orbital/game/FreightNetwork.java) coordena o envio e a chegada. [FreightRecovery](../core/src/orbital/game/FreightRecovery.java) compara a identidade de [FreightTrip](../core/src/orbital/game/FreightTrip.java) com os recibos do [SectorInfo](../core/src/orbital/game/SectorInfo.java). [CampaignStore](../core/src/orbital/game/cloud/CampaignStore.java) valida o frete antes da restauração. [CampaignSync](../android/src/orbital/android/CampaignSync.java) verifica a versão escolhida em conflitos sucessivos. [CampaignProfile](../core/src/orbital/game/cloud/CampaignProfile.java) mantém a substituição do inventário e a união exclusiva dos desbloqueios.
- **Comportamento.** Persistir identificador e estado de cada transferência para reconhecer operações já aplicadas após interrupção. Aceitar viagens de saves antigos. Manter carga bloqueada rastreável se faltar espaço ou a colônia desaparecer. Em conflito, preservar a cópia não escolhida e restaurar a escolhida sem misturar saldos.
- **Teste.** Ampliar [FreightTripTest](../tests/src/test/java/FreightTripTest.java) e [CampaignCloudTest](../tests/src/test/java/CampaignCloudTest.java) com testes de integração. Interromper antes e depois do débito, do crédito e da baixa da viagem. Reabrir duas vezes, repetir a entrega e testar destino cheio, base perdida, save antigo e conflito entre dois aparelhos.
- **Economia.** Com produção e consumo suspensos, iniciar com 1.000 unidades na origem e 100 no destino. Enviar 300. A sequência esperada em origem / trânsito / destino é `1.000 / 0 / 100 → 700 / 300 / 100 → 700 / 0 / 400`. O total permanece em 1.100 e o inventário global fica inalterado. Perda ou duplicação bloqueia a etapa 2.

### Semana 1 · P0 · Medição e estabilidade

- [x] Definir coleta local opcional, dados mínimos e duração do armazenamento. Reavaliar consentimento e privacidade antes de qualquer agregação externa.
- [x] Registrar início e conclusão do tutorial, primeira extração, automação, lançamento, envio, bloqueio, entrega, expedição, extração de carga, retorno offline e marcos de nível.
- [x] Validar em BlueStacks x86_64 (1600 × 900) a opção inicialmente desligada, D0, grupo novo, início do guia, pulo sem conclusão, repetição com conclusão, lançamento em Quatia e persistência após encerrar e reabrir o processo.
- [ ] Validar tela pequena e ARM64, relatório dos eventos de mineração e automação, frete, expedição e restauração real pelo Play Games. D1, D7 e D30 permanecem testados apenas com relógio simulado na JVM.
- [x] Separar os marcos de campanhas novas, existentes e restauradas durante a observação. Conferir que reabrir o relatório persistido não duplica eventos de primeira conquista.
- [x] Preparar a medição de inicialização, memória, quadros, temperatura e bateria com cenário local reproduzível.
- [x] Executar o teste prolongado de fábrica, mapa e viagens repetidas. Registrar ambiente, versão e duração.
- [ ] Medir temperatura e consumo em aparelho ARM físico, desconectado do carregador, por 30–60 min.
- [x] Avaliar o custo da varredura periódica de setores em FreightNetwork e das transições 3D antes de otimizar.

**Prioridade 9 · Estabilidade Android**

O teste usa [StabilityCheckpoint](../tests/adb/StabilityCheckpoint.java) e [StabilityWorld](../tests/adb/StabilityWorld.java) em um APK isolado. Cada ciclo de 100 s tem 22 s com 64 linhas de 64 esteiras, 15 s no mapa com rotação e três janelas de 21 s para viagens de 10 unidades de cobre entre dois setores de Lúmen. As fontes e os descartes da fábrica são blocos de teste. A carga sai do núcleo, com reposição de combustível entre ciclos apenas no cenário de teste. Os saldos, a baixa da viagem e o encerramento das cenas são verificados após cada entrega.

[StabilityProbe](../core/src/orbital/diagnostics/StabilityProbe.java) fica inativo na execução normal. Na medição, o intervalo entre atualizações do jogo inclui simulação e renderização, sem medir a apresentação física da tela. P50, P95 e P99 usam faixas de 0,1 ms, limitadas a 1 s. Máximo e contagens usam os tempos originais. Registrar quadros acima dos orçamentos de 30 e 60 FPS e pausas a partir de 100 ms. O tempo da varredura inclui a entrega quando ela ocorre. A transição mede a primeira chamada de desenho de cada fase 3D na CPU, sem isolar o tempo de GPU.

Para reproduzir em x86_64, usar PowerShell 7 com dependências Gradle locais e bibliotecas EOS pré-compiladas em `android/build/funnel-prebuilt/x86_64`. Executar [Build-Stability.ps1](../tests/adb/stability/Build-Stability.ps1) e depois [Run-Stability.ps1](../tests/adb/stability/Run-Stability.ps1) com `-Serial ENDEREÇO -Cycles 18 -Adb CAMINHO_DO_ADB`. O executor usa somente `com.orbital.peterson.stabilitytest`, exige pacote de teste ausente e o remove ao terminar. O APK fica em `android/build-stability-p9/outputs/apk/debug` e os registros em `android/build/stability-p9/run-*`. Para comparar execuções, passar os arquivos `stability.log` como argumentos de `python tests/adb/stability/summarize.py`. Um ciclo serve para conferência rápida e 18 ciclos cobrem 30 minutos.

Na referência de 30 minutos, a varredura de 3.453 setores levou em média 0,155 ms na fábrica e 0,260 ms nas viagens, com máximo de 3,88 ms. A frequência e as regras de entrega permanecem iguais. Nas viagens repetidas, a geração do terreno coincidiu com transições de 40–45 ms. [VoyageGeometry](../core/src/orbital/graphics/g3d/VoyageGeometry.java) mantém os vértices de até duas paisagens e compartilha os índices da malha. As texturas, malhas e o buffer de partículas são liberados ao fechar a cena.

**Referência de 18/12/2026** · APK isolado 2.0.1-debug (201), Android 14 x86_64, 1600 × 900, ADB `192.168.4.56:45349`. A execução `run-20261218-135835` já incluía a liberação dos recursos 3D. Durou 1.801 s com 18 ciclos e 54 entregas verificadas. O PSS amostrado começou em 175.210 KB, atingiu 190.249 KB e terminou em 166.872 KB. A tela de login do Play Games interferiu no tempo até o carregamento. O Android registrou 3.266 ms para iniciar a atividade. O alvo permaneceu ligado à energia, com bateria em 85%, leitura de 35 °C e estado térmico 0. A identificação do modelo divergiu da impressão digital do sistema. A validação de autonomia em ARM físico continua pendente.

| Cenário de referência | FPS médio | Pior P95 por janela | Máximo | Acima de 16,67 ms¹ | Acima de 33,33 ms¹ | ≥ 100 ms |
|---|---:|---:|---:|---:|---:|---:|
| Fábrica | 59,96 | 18,6 ms | 89,21 ms | 11.872 | 4 | 0 |
| Mapa | 59,95 | 18,7 ms | 168,39 ms | 8.162 | 3 | 1 |
| Viagens | 59,86 | 19,2 ms | 225,21 ms | 34.173 | 56 | 1 |

¹ Os limites usados são 1/60 e 1/30 de segundo. Oscilações pequenas ao redor de 60 FPS entram na primeira contagem.

**Comparação após as correções** · No mesmo alvo, `run-20261218-142950` durou 300 s, com três ciclos e nove entregas. A atividade abriu em 4.054 ms e o cliente carregou em 10.033 ms, sem erro de miniatura no log. Comparando as viagens 2 a 9 de cada execução, a mediana dos maiores tempos de transição por viagem passou de 41,05 para 19,88 ms. A primeira transição ainda levou 161,99 ms. O PSS começou em 180.157 KB, chegou a 200.208 KB e terminou em 175.938 KB. As durações diferentes impedem concluir que o uso de memória melhorou.

| Cenário atualizado | FPS médio | Pior P95 por janela | Máximo | Acima de 16,67 ms¹ | Acima de 33,33 ms¹ | ≥ 100 ms |
|---|---:|---:|---:|---:|---:|---:|
| Fábrica | 59,87 | 19,0 ms | 110,66 ms | 1.983 | 2 | 1 |
| Mapa | 59,74 | 19,2 ms | 177,58 ms | 1.323 | 2 | 1 |
| Viagens | 59,85 | 18,9 ms | 198,55 ms | 5.671 | 7 | 1 |

**APK final · 30 min 01 s** · A execução `run-20261218-143538` passou pelos 18 ciclos e 54 entregas no mesmo alvo. A atividade abriu em 3.616 ms e o cliente carregou em 9.472 ms. O PSS inicial, máximo e final foi de 164.001, 192.813 e 158.475 KB. O pico ficou acima da referência, sem crescimento contínuo observado. A mediana do maior tempo de transição por viagem, excluída a primeira em cada ensaio prolongado, caiu de 37,55 para 16,43 ms. O máximo na primeira viagem foi de 154,60 ms para a transição. Os intervalos acima de 33,33 ms nas viagens caíram de 56 para 17.

| Cenário final | FPS médio | Pior P95 por janela | Máximo | Acima de 16,67 ms¹ | Acima de 33,33 ms¹ | ≥ 100 ms |
|---|---:|---:|---:|---:|---:|---:|
| Fábrica | 59,98 | 18,9 ms | 99,12 ms | 11.884 | 2 | 0 |
| Mapa | 59,95 | 19,2 ms | 167,78 ms | 8.171 | 3 | 1 |
| Viagens | 59,90 | 19,0 ms | 190,25 ms | 34.143 | 17 | 1 |

- [x] Repetir o ensaio prolongado com as correções finais.
- [x] Investigar pausas de primeiro uso no mapa e na primeira viagem. Ver medições e limites na semana 13.

### Semana 2 · P0 · Primeiros dez minutos

O guia usa as ações da campanha e funciona com as métricas desligadas. A validação no Android mostrou que a Broca Mecânica não aparece no catálogo de construção. [Blocks.hideModuleOnlyDrills](../core/src/orbital/content/Blocks.java) reserva essas brocas aos módulos de nave. Por isso, a entrega inicial usa a mineração contínua da nave pilotada, sem tornar as brocas construíveis. [MinerComp](../core/src/orbital/entities/comp/MinerComp.java) confirma a extração e verifica se o estoque do núcleo aumentou na transferência automática daquele ciclo. Depósitos manuais não contam como automação. O frete interplanetário permanece separado.

Depois da entrega, a dica indica Gier e o tempo de pesquisa de artefato se houver uma pesquisa real em curso. Quando a fila está vazia, explica como iniciar a pesquisa. **Rever tutorial** reinicia as dicas sem redefinir os registros de concessão da frota ou de ataque.

- [x] Tutoriais de menu e Mapa Estelar disponíveis.
- [x] Priorizar a campanha no primeiro acesso e manter Battle Royale disponível.
- [x] Guiar pouso, extração, produção automática e entrega local sem remover requisitos interplanetários.
- [x] Mostrar a próxima descoberta e o estado real da pesquisa. Permitir pular e rever explicações sem exigir compra ou login para o guia.
- [x] Validar no BlueStacks o primeiro acesso, a entrega por mineração contínua, a retomada após reiniciar e a saída do guia. Pular tutorial encerra as dicas da campanha e mantém dicas gerais habilitadas.
- [ ] Conferir no layout ARM por toque e validar a apresentação do contador quando houver uma pesquisa ativa. No ADB a fila estava vazia.
- [ ] Medir com iniciantes o pouso e a extração até 90 s, produção automática até 5 min e entrega até 10 min.
- [ ] Observar jogadores iniciantes sem instruções externas e registrar onde precisam de ajuda.

### Semanas 3 e 4 · P0 · Integridade da campanha

#### Regra de recuperação

| Estado persistido | Ação |
|---|---|
| Sem viagem | Não há débito pendente para executar. |
| Viagem na origem, sem recibo | O débito já ocorreu. Aguardar o prazo e tentar descarregar. |
| Viagem antiga sem identificador | Derivar o mesmo identificador dos setores, item, quantidade e horários originais antes de recalcular o prazo. |
| Saldo e recibo gravados, viagem ainda presente | Encerrar a viagem sem creditar novamente, mesmo se o destino estiver cheio. |
| Destino sem base ou sem espaço | Manter a carga em trânsito. Recuperar a base, liberar espaço ou confirmar **Devolver à origem** se houver capacidade para a carga inteira. |

Cada recebimento guarda um recibo no mesmo registro persistido do estoque. Uma devolução usa o setor de origem. Não somar ao trânsito uma viagem que já tem recibo. Os recibos são mantidos para reconhecer cópias antigas e aumentam o tamanho do save com o número de entregas.

O relógio local não comprova o tempo real. Se recuar para antes da partida, a viagem reinicia com a duração original limitada a 45 s para viagens antigas e 72 s para as novas. Se avançar além do prazo, a entrega pode ser antecipada. Relógios não decidem o vencedor de conflitos. O Play Games sincroniza setores individualmente. Se o jogador restaurar separadamente uma versão anterior ao recibo e outra anterior ao débito, os saldos podem ser incompatíveis. A recuperação local não garante uma transação atômica entre dispositivos.

- [x] Persistência do frete, inventário global e tratamento de conflitos disponíveis.
- [x] Encerrar e reabrir o processo Android em pontos persistidos antes e depois do débito, após crédito com viagem ainda pendente e após baixa. Conferir a soma de origem, trânsito e destino em cenário sem produção.
- [x] Mostrar o espaço necessário no destino e na origem e identificar carga e setor na confirmação de devolução.
- [x] Validar o motivo do bloqueio e a confirmação na interface Android com campanha pausada, cancelamento, devolução e reabertura.
- [x] Testar na JVM destino cheio, perda da base de destino, recarga e devolução. A origem precisa ter base e espaço para receber a carga. A devolução nunca divide a carga nem usa o inventário global.
- [x] Verificar em testes locais a seleção por hash, os backups dos dois inventários divergentes, restauração repetida, rejeição de identificador inválido, exclusão local e decisão de pedir confirmação.
- [ ] Validar conflitos entre dois dispositivos, escolha da cópia, backup da outra versão, confirmação de restauração e exclusão local sem apagar a nuvem.
- [x] Testar recuo e avanço do relógio na JVM, restauração de setor com viagem antiga e reapresentação de origem pendente após o crédito. Documentar limites da confiança no horário local.

### Semanas 3 e 4 · P1 · Retorno e comunicação

O [cálculo de armazenamento](../core/src/orbital/game/OfflineStorage.java) separa o que entrou no setor do que não coube durante o tempo creditado. A unidade de comparação é um recurso em um setor. A lista prioriza a maior quantidade sem espaço. Em empate, usa planeta, número do setor e nome interno do recurso. Quando o último item ocupa a capacidade exata, o estoque aparece cheio sem indicar perda.

O [painel de estoques](../core/src/orbital/ui/dialogs/OfflineStockPanel.java) permite selecionar o setor prioritário no Mapa Estelar. O jogador decide se deseja usar, enviar ou armazenar mais recursos. O atalho não inicia uma viagem, não gasta recursos e não concede itens adicionais. A opção de métricas locais registra a primeira abertura pelo atalho como `offlineSectorOpened`.

#### Comparação dos tetos de produção

Exemplo controlado de 12 h de ausência, taxa de uma unidade por segundo, estoque inicialmente vazio e sem consumo.

| Teto | Capacidade de 50.000 | Capacidade de 20.000 | Unidades sem espaço no segundo caso |
|---|---:|---:|---:|
| 4 h | 14.400 | 14.400 | 0 |
| 8 h | 28.800 | 20.000 | 8.800 |
| 12 h | 43.200 | 20.000 | 23.200 |

Manter o teto inicial de 4 h. Se o estoque já enche com 8 h, ampliar para 12 h não aumenta o saldo. Antes de alterar a economia, comparar retornos e ocupação dos estoques em jogadores iniciantes. Este cenário não mede D1 ou D7.

- [x] Relatório de ausência e recursos produzidos disponível.
- [x] Destacar estoques cheios e abrir no mapa o setor com mais unidades sem espaço. Comparar 4, 8 e 12 h. Mantido o limite inicial de 4 h.
**Prioridade 5 · Interface do frete**

[ColonyCommand](../core/src/orbital/world/blocks/campaign/ColonyCommand.java) cria a entidade que recebe o toque nas duas centrais. Ambas passam a ter vida e podem sofrer dano. [LegacyCommandTiles](../core/src/orbital/io/LegacyCommandTiles.java) recompõe quadrados completos de 5×5 e 7×7 no carregamento de mapas antigos. Como os blocos estáticos não guardavam a equipe, a recuperação usa a equipe padrão. [ColonyNetworkTest](../tests/src/test/java/ColonyNetworkTest.java) verifica duas centrais vizinhas antes e depois de salvar novamente.

[FreightBlock](../core/src/orbital/game/FreightBlock.java) classifica a chegada para a entrega, o painel de colônias e o acompanhamento 3D. Falta de base, carga inválida e falta de espaço têm mensagens distintas. O painel informa quanto liberar em cada ponta. Confirmar exige que a mesma viagem ainda esteja bloqueada e que a origem possa receber tudo. Cancelar mantém a carga em trânsito. A prioridade 6 substitui os prazos fixos de 15 e 45 segundos. Permanecem a reserva e o limite de 1.000 unidades.

Para repetir no APK isolado `com.orbital.peterson.freighttest`, usar [FreightCheckpoint](../tests/adb/FreightCheckpoint.java) e [FreightUiCheckpoint](../tests/adb/FreightUiCheckpoint.java) com o extra `checkpoint`. Em `ui-full`, verificar 250 espaços faltantes no destino, 50 na origem e devolução desabilitada. Em `ui-return`, cancelar e depois confirmar pelos botões. Conferir os saldos no log `OrbitalFreightTest`.

- [x] Substituir a espera genérica de [FreightStatus](../core/src/orbital/ui/dialogs/FreightStatus.java) pelo motivo e pela quantidade de espaço necessária, quando aplicável.
- [ ] Priorizar duração, recompensa possível e ação principal na expedição. Separar detalhes de carga e pesquisa. Verificar leitura e toque em tela pequena.

**Critério de saída** — Um iniciante conclui o ciclo sem orientação externa, o funil registra a sequência e os testes de interrupção preservam o saldo. Qualquer perda ou duplicação reproduzível bloqueia a expansão econômica.

## 4. Etapa 2 — Dias 31 a 60 · Dar valor às rotas e aos níveis

### Semanas 5 e 6 · P1 · Economia e corredores

- [x] Frete com reserva, limite de carga, capacidade do destino e comando orbital.
- [ ] Mapear quais gastos usam núcleo local, inventário global e carga em trânsito. Decidir se projetos e pesquisas usarão o global e produção usará estoques locais.
- [ ] Prototipar duas colônias complementares, começando por indústria básica em Quatia e materiais especiais em Krios-0.
- [x] Recuperar combustível localmente mesmo com o tanque vazio, sem depender de uma viagem.
- [x] Calcular tempo por distância efetiva dividida pela velocidade constante. Calcular combustível por distância, consumo base, carga e fator do corredor. Evitar aplicar o mesmo desconto duas vezes.
- [x] Comparar rota direta, alternativa e corredor construído. Mostrar distância, custo, reserva restante, capacidade e chegada antes da confirmação.
- [x] Distinguir as opções na lista com símbolos e cor. Verde indica envio disponível, amarelo indica construção e vermelho indica bloqueio.
- [ ] Implementar padrões no mapa e testar seleção de trajetórias sobrepostas.

**Prioridade 6 · Parâmetros iniciais para validação**

[FreightRoute](../core/src/orbital/game/FreightRoute.java) usa unidades de navegação estáveis. No mesmo planeta, a distância direta é 100 mais 50 vezes a distância entre os vetores dos setores, até 200. Entre planetas, começa em 300, soma até 200 pela diferença de raios orbitais multiplicada por 10 e acrescenta 100 entre sistemas diferentes. Os acréscimos geométricos são arredondados ao inteiro mais próximo.

| Rota | Distância efetiva | Consumo por unidade de distância sem carga |
|---|---|---|
| Direta | 100% | 0,05 |
| Econômica | 120% | 0,035 |
| Corredor | 75% | 0,05 |

Arredondar para cima a distância efetiva, depois a duração em segundos (distância ÷ 10) e o combustível (distância × consumo × (1 + carga real ÷ 1.000)). O corredor encurta a distância uma vez. [FreightCorridor](../core/src/orbital/game/FreightCorridor.java) cobra 100 de cobre da origem uma vez por destino e sentido. Ao enviar cobre, a construção respeita a reserva indicada.

[FreightFuel](../core/src/orbital/game/FreightFuel.java) inicia cada setor com 100, inclusive em saves antigos. A recarga automática recupera uma unidade a cada 30 s até 100 pelo relógio local, mesmo com o jogo fechado. O débito acontece na partida. Bloqueio, devolução e entrega não alteram o combustível já gasto. Uma viagem antiga continua com o prazo gravado. O inventário global não financia estas operações. Valores de protótipo, ainda sem medição de reutilização em jogadores reais.

| Fonte | Consumo proposto | Sinal de desequilíbrio |
|---|---|---|
| Mineração e produção offline | Obras e melhorias | Estoque cresce sem uso |
| Fábricas de ligas e componentes | Estações, cargueiros e corredores | Uma colônia atende tudo sozinha |
| Refinarias | Viagens | Jogador fica sem saída |
| Expedições | Pesquisa e especializações | Artefatos deixam de ter utilidade |
| Planetas especializados | Megaprojetos | Excesso de um único recurso limita todo o avanço |

Medir saldo líquido diário e dias de estoque por recurso. Se o consumo for zero, registrar ausência de uso. Avaliar a necessidade das três moedas do plano B2 após medir os estoques.

### Semanas 7 e 8 · P1 · Progressão e contratos

- [x] Níveis 1–100 com atributos e custos crescentes.
- [x] Simular custos, produção e tempo até os níveis 5, 10, 25, 50, 75 e 100. A curva atual soma 1.831,5 vezes o custo básico do nível 1 ao 100, antes de arredondamentos e com multiplicador unitário.
- [x] Revisar combate separadamente. Dano de 3,97× e velocidade de 2,98× podem combinar em cerca de 11,83× de dano por segundo, se ambos se aplicarem integralmente.
- [x] Testar segmentos a cada 5 níveis e bônus de recarga a cada 10 na Broca Planetária. Especialização no nível 50 avaliada e adiada.
- [x] Permitir evolução até o próximo marco com custo total visível. Respeitar saldo, duração e desbloqueios por nível concluído.
**Prioridade 7 · Marcos e evolução em lote**

[EvolutionBatch](../core/src/orbital/game/EvolutionBatch.java) usa os marcos 5, 10, 25, 50, 75 e 100. Na evolução local, a opção de lote inclui as cópias ociosas elegíveis do nível mais baixo do grupo. [A confirmação](../core/src/orbital/ui/dialogs/EvolutionBatchDialog.java) mostra quantidade, duração e saldo por recurso. O núcleo local paga de uma vez a soma dos custos arredondados de cada nível. Cópias trabalham em paralelo. A opção de um nível continua disponível quando o núcleo não comporta o lote.

[BuildingComp](../core/src/orbital/entities/comp/BuildingComp.java) conclui um nível por vez, com o tempo da partida. O alvo futuro não antecipa saúde, desbloqueios ou eventos. O save registra o nível em curso, o marco pago e o tempo já transcorrido na etapa. Construções sem evolução continuam gravando o formato 5. O formato 6 exige o leitor atualizado para recuperar uma fila em andamento.

**Piloto de mineração.** A Broca Planetária (classe `InterplanetaryDrill`) repõe reservas finitas. Não deposita itens no núcleo. Cada segmento aceso representa cinco níveis completos. A cada dez níveis há uma unidade adicional por depósito e ciclo, respeitando a reserva máxima, sem mudar a área nem o intervalo de ativação. No nível 50, a proposta de especialização por raio fica adiada até medir quantos depósitos recebem recarga. Uma área maior pode multiplicar a produção em mapas densos.

**Simulação da Broca Planetária.** Uma construção desde o nível 1, multiplicador de custo 1, sem tempo para coletar recursos, com arredondamento a cada nível. Custos e tempo são acumulados. A última coluna mostra o máximo restaurado em um ciclo em cada depósito elegível, limitado pelo espaço disponível.

| Nível | Cobre | Grafite | Tório | Silício | Tempo em segundos | Recarga por ciclo |
|---|---:|---:|---:|---:|---:|---:|
| 5 | 750 | 600 | 300 | 900 | 17 | 50 |
| 10 | 2.475 | 1.980 | 990 | 2.970 | 49,5 | 101 |
| 25 | 12.900 | 10.320 | 5.160 | 15.480 | 222 | 252 |
| 50 | 47.775 | 38.220 | 19.110 | 57.330 | 759,5 | 505 |
| 75 | 104.525 | 83.620 | 41.810 | 125.430 | 1.609,5 | 757 |
| 100 | 183.150 | 146.520 | 73.260 | 219.780 | 2.772 | 1.010 |

O salto de 10 para 25 exige 12.510 de silício de uma vez. Um núcleo inicial com capacidade de 4.000 por item não comporta esse lote. O jogador pode avançar em etapas menores. Avaliar quantos grupos conseguem pagar cada lote antes de mexer nos custos.

**Combate.** [BulletType](../core/src/orbital/entities/bullet/BulletType.java) aplica o dano e [ReloadTurret](../core/src/orbital/world/blocks/defense/turrets/ReloadTurret.java) aplica a velocidade à recarga. No nível 100, 3,97 × 2,98 = 11,8306 vezes o dano por segundo em condições ideais, antes de restrições de suprimento, mira e energia. Revisão de fórmulas, sem alterar combate ou medir o dano efetivo em partida.

**Prioridade 8 · Contratos locais**

- [x] Disponibilizar três ofertas no botão **Contratos locais** dos comandos Planetário e Interplanetário. O estoque é o do núcleo no setor ativo da campanha solo.
- [x] Mostrar prazo e prêmio antes do aceite. Confirmar entregas de 50 ou do restante e manter o saldo parcial entre sessões.
- [x] Devolver entregas vencidas conforme o espaço disponível. Permitir nova tentativa após recuperar o saldo completo.
- [x] Verificar prazos, capacidade, restauração e pagamento único na JVM.
- [x] Validar os três fluxos na interface Android, incluindo reabertura do processo.

| Oferta | Entrega | Prazo desde o aceite | Recompensa |
|---|---|---|---|
| Abastecimento | 300 de cobre | 24 h | 75 de chumbo |
| Urgência | 150 de chumbo | 30 min | 100 de cobre |
| Pesquisa | 100 de grafite | 48 h | 200 de cobre |

Valores de protótipo em [LocalContract](../core/src/orbital/game/LocalContract.java). Cada oferta concluída paga uma vez por setor. As três juntas consomem, em saldo líquido, 75 de chumbo e 100 de grafite, com saldo de cobre inalterado. Não há custo de combustível, acesso ao inventário global ou exigência de compra. A Pesquisa usa grafite e não concede desbloqueios. Contratos semanais ficam para a etapa seguinte.

[ContractBoard](../core/src/orbital/game/ContractBoard.java) verifica central, setor, saldo e capacidade antes de movimentar itens. [SectorContracts](../core/src/orbital/game/SectorContracts.java) guarda o início, o progresso, o vencimento observado e o resgate no mesmo registro do estoque local. O prazo inclui o tempo fora do jogo. No instante do vencimento, cessa a entrega. Uma meta cumprida a tempo continua resgatável sem prazo. Se faltar espaço, o prêmio aguarda inteiro. Recuperações parciais deixam o restante reservado.

O relógio é local. Uma hora anterior ao aceite impede entregas e um vencimento já gravado não reabre por retrocesso. Restaurar uma cópia antiga restaura também os saldos e recibos daquela versão. A proteção local não garante unicidade entre versões divergentes em dispositivos diferentes.

**Critério de saída** — O jogador explica por que escolheu uma rota, consegue recuperar uma operação sem combustível e conclui um contrato sem inconsistência de saldo. Comparar o uso repetido de frete e o abandono por nível com a etapa 1.

## 5. Etapa 3 — Dias 61 a 90 · Validar retorno e primeira compra

### Semanas 9 e 10 · P1 · Objetivos de longo prazo

- [ ] Testar contratos semanais acumuláveis e um projeto orbital em cinco fases, da fundação à ativação. Mostrar visualmente cada contribuição.
- [ ] Comparar reconhecimento de 5 min e exploração de 15 min com a expedição atual de 30 min. Medir extração bem-sucedida e abandono.
- [ ] Publicar como proposta de comunidade um desafio de eficiência com regras iguais. Antes de recompensas coletivas, validar contribuições no backend.
- [ ] Manter fábricas em 2D superior e concentrar 3D no mapa, viagens e hangar. Padronizar paleta, contraste e silhuetas. Conferir [licenças dos ativos](LICENCIAMENTO_ASSETS.md).
- [ ] Experimentar intervalos ambientais de 20–60 s, evitar repetição imediata de faixas e avaliar fadiga em sessão longa.
- [ ] Preparar gravações sem HUD para lives com evolução da fábrica, comparação entre rotas e conclusão do projeto orbital.

### Semanas 11 e 12 · P2 · Loja mínima, se P0 estiver concluída

- [ ] Testar interesse em uma coleção com prévia gratuita de nave, propulsor e emblema. Manter atributos e legibilidade equivalentes.
- [x] Rever [pagamentos](https://support.google.com/googleplay/android-developer/answer/9858738), [assinaturas](https://support.google.com/googleplay/android-developer/answer/9900533) e [validação de compras](https://developer.android.com/google/play/billing/security) antes da integração.
- [ ] Integrar Play Billing e validação no backend. Separar propriedade comercial do save. Garantir uma concessão por compra válida.
- [ ] Testar compra pendente, confirmação, reenvio, reembolso, reinstalação, troca de aparelho e restauração de campanha. Começar pelo pacote Fundador em ambiente de teste.

**Prioridade 10 · Pacote Fundador em teste**

- [x] Separar o teste de interesse da venda. A [prévia gratuita](../core/src/orbital/ui/dialogs/FounderDialog.java) em Sobre apresenta um conceito de nave, propulsor e emblema. O botão de interesse depende da opção de métricas da campanha. Os eventos locais `founderPreview` e `founderInterest` contam uma primeira ocorrência por coorte. Não representam conversão paga. O preço proposto, a estação, o título e a moldura da oferta final continuam em avaliação.
- [x] Testar o [registro separado de recibos](../supabase/migrations/20261218000000_founder_test.sql) em PostgreSQL local com PGlite 0.6.3 e [respostas simuladas](../tests/adb/founder/receipts.test.mjs). O [verificador](../supabase/functions/_shared/founder.mjs) consulta [ProductPurchaseV2](https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2/getproductpurchasev2), exige compra de teste, produto e conta correspondentes, registra o hash do token e só então solicita [confirmação](https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.products/acknowledge). Repetições usam a mesma linha. Cancelamento é definitivo para aquele token. A propriedade de teste é booleana e independente do save.
- [x] Validar o diálogo no APK isolado em x86_64 com métricas desligadas e ligadas. Após o primeiro toque, o agradecimento permanece ao reabrir na mesma coorte. Para repetir, executar [Build-Founder.ps1](../tests/adb/founder/Build-Founder.ps1) com as dependências da P9 e [Run-Founder.ps1](../tests/adb/founder/Run-Founder.ps1) com `-Serial ENDEREÇO -Adb CAMINHO_DO_ADB` no PowerShell 7.4 ou superior, em 1600 × 900 com escala padrão. O teste abre diretamente o diálogo e grava capturas em `android/build/preview-p10-auth`.
- [ ] Validar interesse com jogadores e concluir os critérios P0. Para o pacote permanente, usar produto único sem assinatura. Manter a venda desativada.
- [x] Incluir [Billing 9.2.1](https://developer.android.com/google/play/billing/release-notes) nos pacotes isolados com `-PfounderProbe`. O [cliente Android](../tests/adb/founder/billing/FounderBilling.java) consulta compras ao abrir, retomar ou restaurar. O catálogo fornece preço e oferta. A compra exige ação manual e sessão autorizada. O aplicativo não concede benefícios nem consome o produto.
- [x] Preparar a [função de teste](../supabase/functions/founder-test/index.ts) com autenticação por ID token do Google, lista de contas de teste permitidas e credenciais do Android Publisher exclusivas do servidor. A conta vinculada ao pedido deriva do identificador autenticado. O pacote fixo é `com.orbital.peterson.foundertest` e o produto único de teste adotado é `founder_test`. A consulta de propriedade local do servidor impede uma segunda compra quando existe concessão sem recibo disponível para revalidação.
- [x] Confirmar pacote, cadastrar produto, configurar [testadores de licença](https://developer.android.com/google/play/billing/test) e cadastrar credenciais.
- [x] Confirmar a compra licenciada e a restauração da versão 202 no mesmo aparelho.
- [ ] Validar reenvio de notificações em ambiente remoto.
- [x] Implementar [notificações de teste](../supabase/functions/founder-notifications/handler.mjs) para compra, cancelamento e reembolso. O servidor consulta o Android Publisher novamente e solicita reentrega pelo Pub/Sub quando a confirmação falha ou o cancelamento ainda não aparece. Cinco testes locais em Node passaram, incluindo simulações de mensagens duplicadas, atrasadas e de origem não autorizada com banco PGlite.
- [ ] Configurar push autenticado, tentativas e fila de mensagens não processadas em ambiente remoto. Validar com uma compra licenciada e um reembolso real de teste.
- [ ] Validar o ciclo real de compra e recuperação com saves restaurados e dois aparelhos.

- [x] Consultar o inventário pelo SDK no ADB e verificar o bloqueio da compra quando o catálogo falha. A consulta retornou `inventory=0` (código de sucesso, não uma quantidade de compras). A captura `android/build/preview-p10/billing.png` mostra o botão desativado.
- [x] Repetir em 19/12/2026 no ADB autorizado `192.168.4.8:5556`. No Android 9 o executor passou a transferir o APK antes de instalar. O Google Play respondeu `inventory=0` e `catalog=0 found=0`, com [PRODUCT_NOT_FOUND (3)](https://developer.android.com/reference/com/android/billingclient/api/UnfetchedProduct.StatusCode) para `founder_test`. Conferir cadastro e disponibilidade do produto para o pacote `com.orbital.peterson.foundertest` e para a conta licenciada. O pacote do aplicativo principal é diferente.
- [x] Em 21/12/2026 o APK de depuração no Android 9 x86_64, ADB `192.168.4.8:5556`, retornou `inventory=0` e `catalog=0 found=1`. A tela exibiu R$ 9,99, entrada com Google e compra bloqueada sem sessão. O erro de produto indisponível observado em 19/12 não se repetiu.

A primeira compilação pode usar `Build-Founder.ps1 -Online` para baixar as dependências. O executor automatizado não envia credenciais reais nem inicia checkout. Para um ensaio autorizado com conta licenciada, consultar o [roteiro de teste](../tests/adb/founder/README.md).

#### Supabase e Android · teste interno de 21/12/2026

- [x] Confirmar pelas capturas do projeto orbital-testes a tabela com RLS, as duas funções SQL e a execução restrita a service_role entre os três papéis consultados. Manter as permissões personalizadas. O painel de exposição padrão substituiria essas permissões.
- [x] Publicar founder-test e cadastrar os três segredos no ambiente de teste conforme capturas e relato do administrador. O POST sem credencial retornou 401. Após cadastrar o certificado usado no Android 9 e incluir a conta de teste na lista do servidor, o login da versão 202 retornou `READY`.
- [x] Integrar o [login Google](../tests/adb/founder/billing/FounderLogin.java) ao cliente de teste. O ID token fica em memória até fechar o diálogo ou receber rejeição. O aplicativo envia o recibo por HTTPS após a compra ou restauração. A validação ocorre no servidor. Nenhum benefício na campanha.
- [x] Gerar e verificar `deploy/android/Orbital-Fundador-Testes-202.aab`, versão 2.0.2-fundador (202), ARM64 e x86_64. O certificado de envio coincide com o da versão 201. Arquivo SHA-256 ao lado do pacote. A versão anterior foi preservada.
- [x] Executar os cinco testes de servidor com Node e PGlite, todos aprovados. O Google Play foi simulado nesses testes. Na suíte geral, 112 de 113 passaram. EvolutionBatchTest.drillBonusMatchesActualRestorationAndRespectsCap esperava 101 e recebeu 200 na linha 176. A geração de minério em rechargeNearby substitui o valor retornado pela reserva da raridade. A mecânica da perfuratriz ficou fora desta alteração.
- [x] Validar no ADB com `Run-Founder.ps1 -Serial 192.168.4.8:5556 -CheckServer`. A prévia e sua persistência passaram. Às 15h03 o APK de depuração chamou o Supabase com uma credencial inválida fixa e registrou `VERIFY` seguido de `AUTH_401`, sem abrir compra. O executor removeu o APK isolado. O AAB assinado não inclui essa entrada de depuração. A segunda execução da suíte geral reproduziu a mesma falha da perfuratriz.
- [x] Na versão 202, testar rejeição da conta ausente da lista (403), autorização após cadastro e compra com cartão de teste aprovado. O administrador confirmou um único registro PURCHASED na tabela. Restaurar e reiniciar com a mesma conta resultaram em VERIFIED. A tela manteve a compra bloqueada.
- [ ] Repetir a restauração em outro aparelho com a mesma conta e testar a recuperação com saves restaurados.

#### Versão 203 · retorno do Google Play

- [x] Corrigir em [FounderBilling](../tests/adb/founder/billing/FounderBilling.java) e [FounderReconciliation](../tests/adb/founder/billing/FounderReconciliation.java) a sequência observada na 202. Depois de VERIFY, o retorno USER_CANCELED invalidava a resposta do servidor. Agora, se o inventário já trouxe o recibo, o aplicativo preserva a validação. Se o retorno chega primeiro, consulta novamente o inventário. Sem recibo e com resposta negativa do servidor, informa que nenhuma compra foi confirmada. Falhas de rede ou autenticação mantêm a compra bloqueada.
- [x] Rodar oito verificações da lógica de retorno na JVM e no Android 9 x86_64 pelo ADB `192.168.4.8:5556`. Os cinco testes de servidor passaram com PGlite e Google Play simulado. A versão 202 da Play Store foi preservada. Nova restauração no aparelho retornou QUERY → VERIFY → VERIFIED, com Testar compra desativado. Nenhuma nova compra ou solicitação de reembolso.
- [x] Gerar e assinar `deploy/android/Orbital-Fundador-Testes-203.aab` (2.0.3-fundador, código 203, ARM64 e x86_64). Conferidos manifesto, mesmo certificado de envio da 202, assinatura, integridade do arquivo e soma SHA-256. A publicação fica a cargo do administrador.
- [x] Confirmar a versão 203 instalada pela Play Store no Android 9 via ADB `192.168.4.8:5556`. O recibo foi reconhecido após login e restaurado manualmente. Em nova execução, a sessão antiga recebeu 401, o login renovado retornou VERIFIED e a restauração seguinte também. Testar compra permaneceu desativado.
- [ ] Com outra conta licenciada sem compra, testar uma aprovação e uma saída sem pagamento na versão 203. Conferir confirmação automática sem tocar em Restaurar e uma linha por recibo.

#### Reembolsos automáticos · ambiente de teste · 21/12/2026

- [x] Publicar [founder-notifications](../supabase/functions/founder-notifications/index.ts) no projeto orbital-testes. Cadastrar os três parâmetros de push do [roteiro](../tests/adb/founder/README.md). Validar a identidade Google dentro da função. O endpoint passou de 404 para ativo, com GET 405, POST sem token 401 e token inválido 401. A consulta agregada ao banco mostrou exatamente um recibo PURCHASED. A compra permanece ativa.
- [x] Testar localmente as duas funções com Deno e sete casos em Node com PGlite e Google Play simulado. Três testes de configuração com gcloud simulado. Oito verificações de reconciliação passaram na JVM e no ADB. Nenhum reembolso iniciado.
- [x] Preparar [configuração do Pub/Sub](../tests/adb/founder/setup-founder.py) com tópico, assinatura autenticada, novas tentativas e fila de falhas. O objetivo é revogar a propriedade após um cancelamento confirmado pelo Google, sem solicitar devoluções de dinheiro.
- [ ] Confirmar a execução no projeto orbital-play-games e vincular o tópico no Play Console para produtos únicos. Enviar o diagnóstico do Play Console e conferir TEST_RECEIVED e HTTP 204. Verificar que a contagem de recibos não mudou.
- [ ] Com autorização específica, reembolsar e revogar uma compra licenciada de teste. Confirmar CANCELLED no banco, ausência de reativação por reenvio e perda de propriedade após nova consulta no Android. Não apagar o registro de compra.

### Semana 13 · Revisão

- [x] Preparar a [comparação local de D1, D7 e D30](../tools/review_retention.py) e testar os limites de idade, dias ausentes, restauração, datas inválidas e duplicidade. Nove testes da revisão passaram com dados sintéticos em 19/12/2026.
- [x] Ampliar o [relatório de marcos](../tools/review_milestones.py) para D0, D1, D7 e D30 completos, com contagens por grupo, período, versão e origem. Medir por instalação a primeira entrega, automação, conclusão do guia, bloqueio de frete, repetição de rota, aceite, conclusão e resgate de contratos, prévia e interesse.
- [ ] Comparar coortes da mesma idade. Para D30, incluir somente instalações com 30 dias completos de observação.
- [ ] Revisar relatos de perdas, estabilidade, repetição de rotas, conclusão dos contratos, prévias e conversão, quando disponível.
- [x] Validar a coleta técnica e a persistência no Android e conferir a saída pelo analisador. O relatório inclui uma seção de conferência mesmo durante D0. Os totais dessa seção não são taxas.
- [x] Registrar uma recomendação provisória com as evidências disponíveis.
- [ ] Reavaliar a decisão de produto com coortes reais, relatos de jogadores e o ciclo de pagamento validado.

**Recomendação em 19/12/2026** — Priorizar a experiência inicial e manter a loja em teste. Investigar as pausas de primeiro uso antes de ampliar contratos. Os ensaios controlados confirmam o funcionamento dos marcos, mas ainda não mostram demanda ou abandono entre jogadores.

| Tema | Evidência disponível | O que falta |
|---|---|---|
| Perdas e estabilidade | No cenário da semana 13 os saldos bateram e a segunda tentativa de resgate foi recusada. No ensaio de 30 minutos da prioridade 9 houve duas pausas de pelo menos 100 ms, no mapa e na primeira viagem. | Reunir relatos de perdas e medir sessões reais, inclusive em ARM64. |
| Rotas e contratos | Duas entregas consecutivas e um contrato concluído no mesmo cenário de teste. | Comparar instalações elegíveis da mesma idade com uso espontâneo. |
| Prévia e conversão | O roteiro acionou o botão de interesse. Na prioridade 10 o catálogo passou a oferecer o produto e o teste interno confirmou um recibo. | Medir interesse espontâneo e validar recibos, reembolso e restauração antes de considerar venda. |

#### Pausas na primeira abertura do mapa e na primeira viagem

No cenário da prioridade 9 em Lúmen, o diálogo abriu em 4,71 ms na referência. O primeiro desenho dos corpos levou 54,73 ms e a passagem transparente, incluindo atmosfera, grade e efeitos, levou 34,36 ms. O portal não apareceu nesse recorte. Na viagem, a carga inicial dos modelos levou 35,73 ms e a criação do terreno, 32,89 ms. Esses tempos de CPU são partes do intervalo entre quadros.

[ScenePreparation](../core/src/orbital/graphics/g3d/ScenePreparation.java) começa após 750 ms no planeta da campanha. Calcula a geometria da lua ou do planeta e o relevo de partida em segundo plano com dados separados. O desenho aproveita o resultado se ele já estiver pronto e corresponder à malha atual. Se o mapa interativo abrir antes desse prazo, [CampaignGeometry](../core/src/orbital/graphics/g3d/CampaignGeometry.java) antecipa o cálculo para a malha atual. O mapa usa a malha leve até o resultado ficar pronto, sem aguardar a tarefa na thread gráfica. Uma troca de planeta descarta o resultado anterior. Outras malhas e falhas do executor mantêm o caminho direto. A thread gráfica distribui as texturas, modelos e shaders em sete etapas compartilhadas separadas por pelo menos 200 ms, seguidas de duas etapas para a partida descritas abaixo.

A primeira versão reduziu os picos do mapa e da viagem, mas uma etapa de preparação durante a fábrica atingiu 100,72 ms. Na repetição, atingiu 15,46 ms. [DetailPreparation](../core/src/orbital/graphics/g3d/DetailPreparation.java) passou a decodificar uma imagem de detalhe por vez em segundo plano. A criação das texturas continua na thread gráfica. Os registros `stepsUs` listam, em microssegundos, os envios de rocha e metal, o shader de superfície, os modelos de carga, plataforma e depósito e o shader de terreno.

Para reproduzir, executar [Build-Stability.ps1](../tests/adb/stability/Build-Stability.ps1) e [Run-Stability.ps1](../tests/adb/stability/Run-Stability.ps1) com `-Serial 192.168.4.8:5556 -Adb D:/Android/Sdk/platform-tools/adb.exe -Cycles 1`. Reinstalar pelo executor a cada ensaio para reiniciar o processo. Passar os arquivos `stability.log` ao [comparador](../tests/adb/stability/cold_scenes.py), primeiro a referência e depois as repetições da mesma versão. Os valores são máximos por janela, em milissegundos. A fábrica dura 22 s, o mapa 15 s e cada viagem 21 s.

**Resultado de 20/12/2026** — Android 9 x86_64, 1600 × 900, ADB `192.168.4.8:5556`. Uma referência e três execuções finais com reinstalação, mesma sequência e verificação de saldos. Cada execução final durou 100 s. Os nove fretes terminaram com abertura e liberação das cenas. Nenhuma das 15 janelas finais apresentou pausas de 100 ms ou mais.

| Execução | Fábrica (ms) | Mapa (ms) | Primeira viagem (ms) | Maior etapa de preparação (ms) |
|---|---:|---:|---:|---:|
| Referência 20261219-212406 | 197,70 | 103,61 | 116,51 | — |
| 20261220-104802 | 75,61 | 41,88 | 33,05 | 17,15 |
| 20261220-105011 | 74,93 | 40,22 | 34,22 | 23,96 |
| 20261220-105219 | 76,53 | 43,77 | 30,27 | 15,01 |
| Mediana final | 75,61 | 41,88 | 33,05 | 17,15 |

O pico mediano caiu cerca de 60% no mapa e 72% na primeira viagem frente à única referência. O desenho do mapa ainda passou do orçamento de 33,33 ms. A maior etapa de preparação nas três repetições foi o modelo de carga. As medições incluem variação do sistema e de caches do dispositivo. O tempo entre atualizações não mede a apresentação física da tela.

- [x] Validar o primeiro acesso ao mapa a partir da campanha em Lúmen, seguido da primeira viagem. Conferir visualmente mapa e lançamento e testar igualdade de geometria na JVM.
**Abertura imediata em Lúmen** — Acrescentar `-Immediate` ao comando de execução acima. A primeira fase solicita o mapa a partir de 250 ms e invalida o teste se atingir 750 ms ou se alguma etapa de preparação já tiver terminado. Esta variante omite a medição da fábrica e mantém 15 s de mapa e três viagens. O campo `detailMs` mede da solicitação até a seleção da malha completa para desenho, antes do envio à GPU. O campo `previewFrames` conta desenhos leves anteriores. Usar somente registros da mesma variante no comparador.

- [x] Medir e corrigir a abertura imediata da campanha em Lúmen no ADB `192.168.4.8:5556` em 20/12/2026. Na compilação isolada, a saída de core e annotations usa `build-stability-p9-menu-map` para preservar a profundidade de diretórios esperada pelo gerador de recursos. Passaram 92 testes JVM em 21 suítes, incluindo pedido único, consumo, descarte e executor indisponível.

| Execução | Pedido (ms) | Pico do mapa (ms) | Pico da primeira viagem (ms) | Detalhe (ms) | Quadros leves |
|---|---:|---:|---:|---:|---:|
| Referência 110032 | 255 | 78,54 | 34,00 | — | — |
| 111634 | 251 | 57,13 | 31,19 | 90,20 | 3 |
| 111815 | 253 | 59,68 | 30,71 | 88,60 | 3 |
| 111957 | 253 | 71,80 | 26,79 | 114,20 | 3 |
| Mediana após ajuste | 253 | 59,68 | 30,71 | 90,20 | 3 |

A mediana do pico do mapa ficou 24% abaixo da referência única. O primeiro desenho opaco caiu de 39,77 ms para 12,75–17,83 ms. A passagem transparente ainda consumiu 27,96–39,66 ms. O tempo até o detalhe inclui vários quadros e pode superar 100 ms mesmo com o mapa já sendo desenhado. As três reinstalações concluíram os nove fretes.

No controle 112138, após 22 s de fábrica, o detalhe foi selecionado em 15,56 ms sem nenhum quadro leve. Os picos foram 44,66 ms no mapa e 29,47 ms na primeira viagem. Somando os quatro ensaios corrigidos, foram 12 entregas e 17 janelas sem intervalo entre quadros de 100 ms ou mais. O executor removeu o pacote isolado.

#### Atmosfera, grade e efeitos no primeiro quadro

- [x] Separar no registro `layers=1-map` os tempos de nuvens, grade com sobreposições de setor, atmosfera com halos, efeitos e demais operações. São tempos de CPU do primeiro desenho. O pico do mapa mede o maior intervalo entre quadros durante 15 s.
- [x] Iniciar a decodificação da rocha em segundo plano ao entrar na campanha. A estrela aproveita a imagem pronta sem aguardar a tarefa. Se ela ainda não estiver disponível, o carregamento direto mantém o efeito. O shader da coroa passou a ser criado ao desenhar uma estrela e posteriormente foi incluído na preparação do menu. A criação das texturas permanece na thread gráfica.
- [x] Reutilizar a transformação dos setores na grade, consultar a opção de atmosfera uma vez por percurso e compartilhar o teste de visibilidade entre nuvens, atmosfera, halo e anéis. Os efeitos mantêm seu próprio raio de visibilidade, inclusive fora do disco do planeta.
- [x] Compilar o APK isolado e validar 93 testes JVM em 21 suítes, incluindo troca de planeta e saída antes e depois da decodificação. As 209 prévias de mapas foram geradas sem erro.

**20/12/2026 — Lúmen, BlueStacks Android 9 x86_64, ADB `192.168.4.8:5556`.** Uma referência com medição por camada e três reinstalações com a otimização, todas com `-Immediate`. Tempos em milissegundos.

| Execução | Grade | Atmosfera | Efeitos | Passagem transparente | Pico do mapa | Pico da primeira viagem |
|---|---:|---:|---:|---:|---:|---:|
| Referência 113147 | 1,25 | 0,69 | 27,35 | 29,92 | 62,05 | 30,99 |
| 114201 | 0,98 | 0,52 | 18,14 | 20,25 | 45,25 | 34,51 |
| 114346 | 1,12 | 0,48 | 20,63 | 22,83 | 50,58 | 26,56 |
| 114534 | 1,44 | 0,68 | 22,11 | 24,87 | 59,32 | 34,55 |
| Mediana | 1,12 | 0,52 | 20,63 | 22,83 | 50,58 | 34,51 |

Nas três repetições, `coronaDecoded=true` confirmou o uso da imagem decodificada. A passagem transparente caiu 24% e o pico do mapa caiu 18% em relação à referência instrumentada. A maior diferença veio dos efeitos. A grade variou inclusive acima da referência. A mediana do pico da primeira viagem subiu de 30,99 para 34,51 ms na comparação com a referência única. A investigação dessa variação está registrada abaixo. A captura 114201 mostrou a grade e o destaque de setor em Lúmen e a atmosfera de Quatia ao fundo.

- [x] Controle 114720 após 22 s de fábrica. A textura já estava na GPU, portanto o desenho não precisou consumir a decodificação pendente (`coronaDecoded=false`). A passagem transparente levou 19,18 ms, o pico do mapa foi 37,10 ms e o da primeira viagem foi 32,58 ms. O mapa abriu sem quadros leves. As quatro execuções corrigidas completaram 12 entregas e 17 janelas sem intervalo de 100 ms ou mais. O pacote isolado foi removido.

#### Variação na primeira viagem

- [x] Instrumentar a saída de Lúmen #0 para #1. No registro `launch`, `send` inclui a gravação do frete, `dialog` mede a construção e exibição da janela, `draw` mede o primeiro desenho da cena, `frame` mede o primeiro intervalo completo e `peakAt` indica quando terminou o intervalo mais longo da viagem. Os três primeiros tempos não cobrem todo o trabalho do quadro.
- [x] Referência 115956 de 20/12/2026 com `-Immediate`. O pico de 30,61 ms ocorreu no primeiro quadro, com envio de 3,27 ms, diálogo de 2,55 ms e desenho de 9,86 ms. Dentro do desenho, os efeitos levaram 3,76 ms e o terreno 3,57 ms. Os picos seguintes foram 16,76 e 21,43 ms.
- [x] [VoyagePreparation](../core/src/orbital/graphics/g3d/VoyagePreparation.java) prepara um conjunto de efeitos e um terreno de partida do planeta da campanha na thread gráfica. Os dois últimos valores de `stepsUs` medem essas etapas. A preparação do terreno exige geometria já calculada. A cena assume a propriedade dos recursos ao usá-los. Sair da campanha, trocar de planeta ou encerrar o renderizador libera os recursos ainda sem uso. Isso antecipa o consumo de memória gráfica até a primeira partida. A criação direta continua disponível para outras origens, partidas antecipadas e viagens seguintes. O envio e a persistência do frete não mudaram.

- [x] 94 testes JVM em 21 suítes sem falhas ou testes ignorados, incluindo consulta das duas geometrias em memória e descarte por ordem de uso.

**Resultados no BlueStacks Android 9 x86_64, ADB `192.168.4.8:5556`**. A tabela compara a referência instrumentada e três reinstalações com `-Immediate`. Tempos em milissegundos.

| Execução | Pico do mapa | Envio | Diálogo | Primeiro desenho | Pico da 1ª viagem | Pico da 2ª | Pico da 3ª |
|---|---:|---:|---:|---:|---:|---:|---:|
| Referência 115956 | 54,81 | 3,27 | 2,55 | 9,86 | 30,61 | 16,76 | 21,43 |
| 121003 | 45,62 | 2,84 | 2,24 | 3,57 | 20,47 | 19,16 | 13,77 |
| 121151 | 53,36 | 3,13 | 2,18 | 1,80 | 19,93 | 15,55 | 13,97 |
| 121338 | 57,19 | 3,79 | 4,20 | 2,22 | 26,26 | 15,88 | 14,68 |
| Mediana após ajuste | 53,36 | 3,13 | 2,24 | 2,22 | 20,47 | 15,88 | 13,97 |

O pico da primeira viagem coincidiu com o primeiro quadro nas quatro execuções. Em relação às três execuções anteriores à instrumentação (114201, 114346 e 114534), a mediana caiu de 34,51 para 20,47 ms e a amplitude caiu de 7,99 para 6,33 ms. A mediana do mapa passou de 50,58 para 53,36 ms. As duas etapas adicionais custaram de 2,99 a 4,64 ms para efeitos e de 2,56 a 2,93 ms para terreno. Resta variação no diálogo e no intervalo fora do desenho medido. Três amostras por versão são insuficientes para generalizar a outros aparelhos.

- [x] Controle 121523 após 22 s de fábrica. Pico de 34,99 ms no mapa e de 22,88 ms na primeira viagem, com 1,90 ms no primeiro desenho. Nas quatro execuções corrigidas, o teste confirmou `preparedFx` e `preparedGround` apenas na primeira viagem, abertura e liberação das cenas, 12 entregas com saldos corretos e 17 janelas sem intervalo de 100 ms ou mais. O pacote isolado foi removido.
#### Partida com preparação incompleta

- [x] Reproduzir sem passar pelo mapa. Acrescentar `-Launch early` ou `-Launch partial` a [Run-Stability.ps1](../tests/adb/stability/Run-Stability.ps1) com um ciclo e sem `-Immediate`. A primeira opção envia o frete a partir de 250 ms, com zero etapas prontas. A segunda envia após a etapa 8, com efeitos preparados e terreno pendente. O [comparador](../tests/adb/stability/cold_scenes.py) recebe a referência e as repetições da mesma variante.
- [x] A referência 123134 teve um intervalo de 124,80 ms no início da viagem, com 104,23 ms no primeiro desenho 3D. A referência 123306 consumiu os efeitos sem o terreno e desenhou em 5,87 ms. Seu maior intervalo (26,86 ms) ocorreu mais tarde, por volta de 4,83 s.
- [x] Durante o escurecimento inicial, [DepartureWindow](../core/src/orbital/graphics/g3d/DepartureWindow.java) permite a [ScenePreparation](../core/src/orbital/graphics/g3d/ScenePreparation.java) avançar uma etapa por atualização, sem esperar os intervalos normais. A tela mantém a sobreposição do frete e o fundo preto enquanto prepara a cena. A espera termina ao concluir as etapas ou atingir 5% da fase de lançamento, limitada a 250 ms inclusive com relógio parado. Se faltarem recursos, a criação direta permanece disponível. A partida e a entrega continuam usando os horários originais. O primeiro intervalo da interface e o primeiro desenho 3D podem ocorrer em quadros diferentes. `renderedByMs` mede até a atualização seguinte ao primeiro desenho, a partir do pedido.

- [x] 96 testes JVM em 21 suítes sem falhas ou testes ignorados. As verificações cobrem limite da transição, relógio parado e retrocesso do relógio.
- [x] Validar as duas janelas de partida em Lúmen no BlueStacks Android 9 x86_64, ADB `192.168.4.8:5556`, em 20/12/2026. Cada linha corrigida mostra a mediana de três reinstalações. Cada referência corresponde a uma execução sem o ajuste. Tempos em milissegundos.

| Etapas concluídas ao enviar | Execuções | Primeiro intervalo | Custo do desenho 3D inicial | Cena desenhada até | Pico da primeira viagem |
|---|---|---:|---:|---:|---:|
| 0, referência | 123134 | 124,80 | 104,23 | — | 124,80 |
| 0, corrigido | 124243, 124546, 152257 | 20,09 | 2,86 | 145,40 | 25,07 |
| 8, referência | 123306 | 26,71 | 5,87 | — | 26,86 |
| 8, corrigido | 124415, 152122, 152423 | 17,05 | 2,95 | 31,23 | 23,12 |

O pico mediano da primeira viagem com zero etapas ficou 80% abaixo da referência. A interface responde durante a preparação, mas a cena 3D pode aparecer mais tarde. A referência desenhava no primeiro quadro e não tinha a medição separada de `renderedByMs`. Nos seis ensaios corrigidos, apenas a primeira viagem consumiu os recursos preparados. Os 18 fretes terminaram com saldos corretos e sem intervalos de 100 ms ou mais. Houve um pico isolado de 63,88 ms aos 11,00 s da segunda viagem em 124243, fora da partida e sem causa identificada.

- [x] Controle 152555 após 22 s de fábrica e 15 s de mapa. A primeira viagem desenhou no primeiro quadro, com pico de 27,99 ms. Somando o controle aos dois cenários, foram 21 entregas e 23 janelas sem intervalos de 100 ms ou mais. O pacote de testes foi removido e o aplicativo debug permaneceu instalado.

#### Pico de 63,88 ms na segunda viagem

- [x] Revisar 14 registros históricos com `peakAt`. Só o ensaio 124243 atingiu seu máximo perto de 11 s na segunda viagem. O primeiro quadro dessa viagem levou 18,43 ms. O registro antigo continha máximos separados de varredura e transição, sem identificar o que ocorreu no quadro de 63,88 ms.
- [x] Repetir no ADB `192.168.4.8:5556` com `-Launch early -Cycles 1` e reinstalação. [StabilityFlight](../tests/adb/StabilityFlight.java) guarda o maior intervalo encerrado entre 10 e 12 s (`middle`) e o maior com desenho da cena após 1 s (`moving`). Cada amostra inclui tempo de CPU da thread, tempo de desenho e varredura no mesmo intervalo, fase e troca de fase. Os tempos se sobrepõem. A saída é formatada após a medição. O executor também preserva avisos de coleta de memória, quando disponíveis.
- [x] As duas referências instrumentadas mostraram 2.927 e 2.987 formatações do status na segunda viagem. [FreightCountdown](../core/src/orbital/ui/dialogs/FreightCountdown.java) reutiliza o texto por segundo exibido na viagem e na lista de colônias, invalida ao mudar a chegada e volta a consultar bloqueios e espaço disponível a cada atualização após o prazo. A barra de progresso continua fluida e o cálculo do frete não mudou. O teste verifica também a contagem de formatações antes do prazo.

**20/12/2026, BlueStacks Android 9 x86_64**. Cada execução começou em processo novo. Os intervalos abaixo são máximos da segunda viagem em milissegundos. A última coluna inclui as atualizações após o prazo, quando a situação do destino pode mudar.

| Execução | Entre 10 e 12 s | Viagem completa | Formatações do status |
|---|---:|---:|---:|
| Referência 153706 | 10,30 | 24,73 | 2.927 |
| Referência 153835 | 9,27 | 17,20 | 2.987 |
| 154838 | 8,64 | 17,75 | 153 |
| 155008 | 8,67 | 17,30 | 159 |
| 155137 | 10,25 | 18,45 | 159 |
| 155302 | 10,37 | 20,98 | 156 |
| 155427 | 7,75 | 16,28 | 160 |

- [x] 98 testes JVM em 22 suítes, sem falhas ou testes ignorados. O APK atualizado completou cinco execuções com 15 entregas, saldos corretos e 16 formatações da contagem regressiva em cada viagem de 16 s. Nenhuma das 15 janelas atingiu 100 ms. O executor removeu o pacote isolado.
- [ ] A causa do intervalo original continua indeterminada. O pico não se repetiu nas duas referências nem nas cinco execuções após a otimização. A redução nas formatações é confirmada, mas as medições não permitem atribuir a pausa ao texto. Caso volte a ocorrer, correlacionar `middle` e `moving` com o log do Android e uma captura de escalonamento da thread e da GPU.

- [ ] Medir o uso de memória gráfica em ARM64.

#### Menu principal e troca de planetas

- [x] Medir a abertura sem setor de campanha. Executar [Run-Stability.ps1](../tests/adb/stability/Run-Stability.ps1) com `-Serial 192.168.4.8:5556 -Adb D:/Android/Sdk/platform-tools/adb.exe -Cycles 1 -MenuMap`. O [ensaio](../tests/adb/StabilityMenuMap.java) chama a ação do menu `ui.planet.show()` após a tela inicial e usa `viewPlanet` como os botões laterais. Não simula os toques do jogador. Lúmen e Krios-0 são desbloqueados apenas no pacote isolado. Cada tela fica aberta por cinco segundos.
- [x] Separar a leitura do modelo em [ModelGeometry](../core/src/orbital/graphics/g3d/ModelGeometry.java). [MenuPreparation](../core/src/orbital/graphics/g3d/MenuPreparation.java) antecipa a leitura dos vértices e a decodificação da imagem do portal em segundo plano. A thread gráfica publica os recursos em etapas. Isso antecipa uso de memória para o menu, mesmo que o jogador não abra o mapa. Se a preparação ainda não terminou, o carregamento direto do portal permanece disponível.
- [x] Usar [MapGeometry](../core/src/orbital/graphics/g3d/MapGeometry.java) nas malhas de mundos e luas fora do planeta atual da campanha. A malha leve mantém a navegação enquanto a detalhada é calculada. Há no máximo um pedido pendente por vez durante a navegação. Uma malha diferente não consome o resultado anterior. Fechar o diálogo descarta a referência pendente. A campanha mantém a preparação conjunta de terreno e planeta.
- [x] Investigar a primeira versão. O pico da visão geral caiu de 174,72 ms para 54,28 e 54,63 ms nas duas primeiras execuções. No ensaio 161618, um intervalo de 300,52 ms interrompeu o teste. O registro atribuiu 249,72 ms à passagem de efeitos e 8,89 ms ao portal. Não foi possível isolar a causa dentro dessa passagem. A revisão seguinte antecipou a criação do renderizador de partículas e do shader da coroa em atualizações separadas. O campo `menuPrepMaxMs` mede o maior custo síncrono de uma atualização da preparação até o pedido de abertura, sem incluir a execução da tarefa paralela.

**20/12/2026 — Android 9 x86_64 no BlueStacks**. Maiores intervalos entre quadros em ms, por janela de cinco segundos. A preparação é o maior tempo síncrono medido por chamada no menu.

| Ensaio | Preparação | Sistema | Quatia | Lúmen | Krios-0 | Volta a Quatia |
|---|---:|---:|---:|---:|---:|---:|
| Referência 160140 | — | 174,72 | 32,98 | 37,59 | 29,42 | 23,16 |
| 162552 | 5,66 | 43,24 | 10,76 | 16,24 | 19,73 | 8,19 |
| 162648 | 11,59 | 40,55 | 12,29 | 16,18 | 7,14 | 6,61 |
| 162951 | 6,36 | 46,38 | 11,46 | 22,10 | 8,14 | 8,53 |
| Mediana final | 6,36 | 43,24 | 11,46 | 16,24 | 8,14 | 8,19 |

- [x] 99 testes JVM em 22 suítes sem falhas ou testes ignorados. Incluem leitura paralela do portal, escala das coordenadas de textura, troca rápida de malha e descarte antes da conclusão. O gerador de recursos e os testes usam pastas isoladas, atualmente `build-stability-p9-startup`.
- [x] Três percursos finais completos, com 15 janelas sem intervalo de 100 ms ou mais. O custo do portal no primeiro desenho passou de 88,72 ms para 5,40–6,07 ms. Cada seleção de planeta usou de três a cinco desenhos leves antes do detalhe, selecionado entre 20,37 e 39,56 ms após o pedido. O indicador mede a seleção da malha antes do envio à GPU. Houve inspeção visual de Quatia e Lúmen na versão intermediária e de Krios-0 na final.
- [x] Controle 163045 na campanha com `-Immediate`. Pico de 39,02 ms no mapa e de 22,79, 15,64 e 17,80 ms nas três viagens, todas com saldos corretos. O pacote de testes foi removido e a instalação debug permaneceu no dispositivo.
- [x] Registrar a falha nativa de inicialização 162740. A thread RenderThread terminou com SIGABRT em `libhwui / EglManager::initialize` antes da abertura do mapa, com a mensagem `Assertion failed: !glInterface.get()`. Essa tentativa não gerou medidas e está fora da tabela. O diagnóstico ficou em `android/build/stability-p9/run-20261220-162740/native-crash.log`. O executor substituiu a espera de `am start -W` por uma consulta ao PID com limite de 20 s. Isso evita a espera indefinida observada no teste, sem resolver a causa da falha nativa.
#### Inicialização nativa no BlueStacks

- [x] Localizar a falha do ensaio 162740. O processo 19809 abortou na thread 19835, dentro de `libhwui.so`, em `EglManager::initialize`, chamado por `createSurface` e `SkiaOpenGLPipeline::setSurface`. A pilha não identifica a origem do estado EGL inválido. O ensaio terminou antes do evento de carregamento do jogo.
- [x] Mitigar o caminho observado na janela de [AndroidLauncher](../android/src/orbital/android/AndroidLauncher.java). O [manifesto](../android/AndroidManifest.xml) inicia essa atividade com a aceleração da interface Android desabilitada. [LauncherWindow](../android/src/orbital/android/LauncherWindow.java) habilita a aceleração antes da criação da interface, exceto quando coincidem API 28, ABI principal `x86_64` e atividade HOME `com.bluestacks.launcher.activity.HomeActivity`. A [documentação Android](https://developer.android.com/develop/ui/views/graphics/hardware-accel) descreve a habilitação por janela. A configuração não altera as outras atividades nem a solicitação de OpenGL do jogo. Uma versão do emulador com outro launcher não ativa a exceção.
- [x] Acrescentar [StabilityStartup](../tests/adb/StabilityStartup.java) ao APK isolado. O modo `-Startup compat` verifica a janela anexada sem HWUI acelerado e o contexto OpenGL ES ativo no carregamento. O modo `-Startup accelerated` espera a janela acelerada e serve para aparelhos x86_64 fora da exceção. O parâmetro apenas verifica o comportamento. Não força a seleção. O executor preserva o registro nativo do PID do teste quando detecta sua saída durante a execução.

Para reproduzir uma instalação limpa, executar no PowerShell:

```powershell
./tests/adb/stability/Run-Stability.ps1 -Serial 192.168.4.8:5556 -Adb D:/Android/Sdk/platform-tools/adb.exe -Startup compat
```

**Resultados de 20/12/2026 no ADB `192.168.4.8:5556`**. APK debug isolado, Android 9 x86_64, instalação nova em cada execução.

- [x] Dez ensaios `-Startup compat` entre 163851 e 164139 confirmaram `hwui=false`, política válida e OpenGL ES 3.2 ativo. A mediana entre a entrada de `AndroidLauncher.onCreate` e `ClientLoadEvent` foi de 5.546 ms, com mínimo de 4.063 e máximo de 6.715 ms. A medida exclui a criação do processo e não estima o custo da mudança sem uma série de controle.
- [x] Ensaio 164152 com `-MenuMap`. As cinco telas passaram. Pico de 40,50 ms na visão geral e de até 17,05 ms nas seleções de planeta. A captura de Lúmen confirmou o desenho 3D e a interface.
- [x] Ensaio 164241 com `-Immediate`. Mapa em campanha com pico de 46,54 ms, três viagens com picos de 23,27, 18,11 e 15,97 ms e saldos conferidos. Nenhum aborto nativo nas 12 inicializações. O executor removeu o pacote de teste e preservou o aplicativo debug.
- [ ] A falha original foi intermitente. A mitigação evita o caminho acelerado da janela neste ambiente, sem demonstrar a eliminação da causa no sistema. Verificar a janela acelerada em outro Android e repetir em ARM64 físico. O APK de estabilidade atual exige x86_64. O teste isolado não valida o login normal do Google Play Games. Revisar os efeitos e o modelo de carga se os picos persistirem.

#### Tempo total de inicialização no Android

- [x] Ampliar `-Startup compat`. O executor lê `/proc/uptime` no aparelho imediatamente antes de `am start`. O APK usa `elapsedRealtime` para medir até o fim do primeiro desenho da interface (`Trigger.uiDrawEnd`). O campo `startupMs` inclui a criação do processo, a atividade, a carga do cliente e o primeiro desenho da tela de boas-vindas. A precisão do início é de cerca de 10 ms. Não inclui a instalação, o tempo até o toque do jogador, a apresentação física do quadro nem o login normal do Play Games. O marcador antigo `loadedMs` mede apenas de `onCreate` a `ClientLoadEvent`.
- [x] Referências de 20/12/2026 em cinco instalações limpas no ADB `192.168.4.8:5556`. Ensaios 171351, 171412, 171427, 171442 e 171457. Mediana total de 6.699 ms. O processamento das prévias pendentes consumiu 1.387 ms na mediana.
- [x] Empacotar sem alterações as 18 imagens e seus metadados de cache v2 da instalação limpa 171528 (195.788 bytes antes da compactação). [BundledPreview](../core/src/orbital/maps/BundledPreview.java) seleciona cada par pelo nome e CRC32 do mapa. Apenas mapas originais do Android sem prévia local válida usam esse caminho. Arquivos ausentes, mapa alterado, dados inválidos ou dimensões divergentes mantêm a geração normal. Mapas personalizados, de mods e da oficina ficam fora desse caminho.
- Para renovar as prévias depois de mudanças nos mapas, cores ou regras de desenho, gerar o cache sem as prévias empacotadas em uma instalação de teste limpa da mesma revisão. Copiar a pasta `files/previews` do pacote de teste antes da desinstalação e executar `python tools/package_map_previews.py <pasta>`. Conferir os pares antigos que perderam referência. O CRC32 detecta mudanças no mapa, não no algoritmo de desenho.

**Resultados em instalações limpas, Android 9 x86_64 no BlueStacks**. Mesmo comando `-Startup compat` e mesmo dispositivo nos dois grupos. Medianas independentes em milissegundos, que não devem ser somadas.

| Medida | Referência | Com prévias empacotadas |
|---|---:|---:|
| Pedido de abertura até primeiro desenho da interface | 6.699 | 5.849 |
| Pedido até entrada de onCreate, estimativa | 946 | 1.109 |
| onCreate até ClientLoadEvent | 5.632 | 4.639 |
| ClientLoadEvent até primeiro desenho da interface | 121 | 137 |
| Processamento das prévias pendentes | 1.387 | 23 |

- [x] Ensaios 172618, 172641, 172819, 172835 e 172850. Os cinco registros confirmaram `welcome=true`, `bundled=18` e `missing=18` (18 prévias ausentes no cache local antes da leitura do pacote). Ganho mediano total de 850 ms ou 12,7%. Intervalo total de 5.663 a 7.710 ms, incluindo o último ensaio com cerca de 2.937 ms antes de onCreate. A tentativa 172657 não produziu uma medida por erro de leitura do PID no PowerShell. O executor passou a tolerar a resposta vazia enquanto espera o processo.
- [x] 100 testes JVM aprovados em 22 suítes. Conferidas as dimensões, equipes e pontos de surgimento dos mapas padrão e a rejeição de mapas personalizados e dimensões incompatíveis. Geração de 209 prévias sem erros. Os 36 arquivos empacotados coincidem byte a byte com a referência. O APK debug incremental passou de 126.132.084 para 128.426.337 bytes. As entradas de prévia ocupam 195.818 bytes no ZIP sem contar os cabeçalhos. Há lacunas de alinhamento e empacotamento no APK incremental, por isso essa diferença total não estima o tamanho de distribuição.
- [x] Controle 172719 com `-MenuMap` passou pelas cinco telas, com pico de 43,10 ms na visão do sistema.
- [x] Controle 172915 com `-Immediate` na campanha. Pico de 59,86 ms no mapa e de 27,51, 20,02 e 18,47 ms nas três viagens, com saldos conferidos. O pacote de testes foi removido e o aplicativo debug permaneceu instalado.
- [ ] Repetir em ARM64 físico, medir reaberturas com cache e separar o tempo de criação do processo e dos serviços anteriores a onCreate.

#### Atlas de sprites no Android · semana 13

- [x] Medir as cinco páginas do atlas principal. Em RGBA, as duas páginas de 4096 × 4096 ocupam 64 MiB cada. As outras três somam 64 MiB.
- [x] Antecipar a leitura e a decodificação de `sprites.png` durante a preparação inicial. Após enviar essa textura ao OpenGL, preparar `sprites4.png` enquanto o Arc carrega as menores. A fila mantém no máximo uma página antecipada. O Arc continua responsável pelas texturas, filtros e mipmaps.
- [x] Restringir a antecipação a processos Android de 64 bits com pelo menos quatro núcleos, 3500 MiB totais, 768 MiB disponíveis e sem indicação de pouca memória. Preservar o atlas reduzido e recorrer ao carregador normal se a tarefa falhar.
- [x] Executar 105 testes JVM em 23 suítes, sem falhas ou exclusões. Os cinco testes de `StartupAtlasTest` cobrem limites de recursos, ordenação, posse da imagem, descarte tardio e falha ou rejeição da tarefa.

Para reproduzir, executar `tests/adb/stability/Run-Stability.ps1 -Startup compat -Serial 192.168.4.8:5556` e alternar com `-SerialAtlas` no mesmo APK de teste. O controle desliga a antecipação. O tempo do atlas vai da consulta das dependências à montagem e exclui trabalho antecipado antes dessa consulta. A espera inclui leitura, decodificação e espera pela fila. O envio mede o tempo na CPU dentro de `loadSync`. O pico residente vem de `VmHWM` até a primeira interface.

**Medições em 20/12/2026 no BlueStacks x86_64, ADB 192.168.4.8:5556**

Dez inicializações isoladas aprovadas, alternando cinco por modo no mesmo APK. A conexão caiu após a sétima. A primeira execução após reconectar demorou 10.540 ms até a interface e está incluída. Cada carga processou cinco páginas, com dois aproveitamentos na versão otimizada e zero no controle.

| Mediana | Controle | Antecipação |
| --- | ---: | ---: |
| Atlas | 1.283 ms | 1.096 ms |
| Espera pelas páginas | 261 ms | 91 ms |
| Envio de texturas | 967 ms | 930 ms |
| onCreate até ClientLoadEvent | 3.800 ms | 4.008 ms |
| Comando de abertura até a primeira interface | 5.376 ms | 5.208 ms |
| Pico residente | 423,5 MiB | 431,7 MiB |

A etapa do atlas caiu 187 ms (14,6%). O aumento de 8,2 MiB no pico mediano justifica manter os limites de memória. O tempo total variou de 4.386 a 7.561 ms no controle e de 4.312 a 10.540 ms com antecipação. A amostra ainda é insuficiente para afirmar ganho consistente na abertura completa.

- [x] Campanha com mapa aberto em 255 ms e três entregas em 78 s (`run-20261220-202700`). Inspeção visual do mapa no menu e na campanha.
- [ ] Investigar o quadro de 111,95 ms na primeira abertura pelo menu (`run-20261220-202533`, limite de 100 ms). A repetição passou nas cinco aberturas, com máximo de 49,65 ms na primeira (`run-20261220-202610`). A relação com o atlas permanece incerta.
- [ ] Repetir em ARM64 físico e validar o atlas reduzido em hardware compatível.

#### Envio de texturas ao OpenGL · semana 13

- [x] Instrumentar cada página em `StartupAtlas.Pages.loadSync`. Os campos `arc_sprites*` e `rows_sprites*` medem milissegundos na CPU, incluindo criação da textura e liberação da imagem. Não há sincronização forçada com a GPU.
- [x] Descartar armazenamento imutável após cinco pares alternados no BlueStacks. A mediana do envio foi de 1.203 ms com `glTexStorage2D` contra 1.182 ms no Arc. As execuções coincidiram em parte com os testes JVM.
- [x] Investigar a espera com amostragem do Android a cada 5 ms. Dentro de `loadSync`, cerca de 1.060 ms apareceram em `glTexParameteri` e 36 ms em `glTexImage2D`. Uma chamada posterior pode aguardar trabalho enfileirado. Esse perfil isolado não comprova custo de cálculo dos filtros.
- [x] Testar alocação sem dados seguida de faixas contíguas de até 1 MiB com `glTexSubImage2D`, preservando pixels, filtros e mipmaps.
- [x] Comparar com o envio original via `-ArcUpload`, mantendo a preparação antecipada nos dois modos. A versão final usa faixas no atlas principal quando o Android atende aos limites de preparação acima e o Arc oferece OpenGL ES 3. Os outros casos mantêm o carregador original.
- [x] Compilação e 107 testes JVM aprovados em 23 suítes. Os testes novos verificam a sequência das faixas, o último bloco parcial, o compartilhamento do buffer sem alteração da posição original e o contrato de descarte do Pixmap.

**BlueStacks x86_64 · 20/12/2026 · 192.168.4.8:5556**

Cinco pares alternados no mesmo APK isolado, após a conclusão do Gradle. Todas as dez inicializações passaram com cinco páginas e duas imagens antecipadas. Logs em `android/build/stability-p9/run-20261220-210226` até `run-20261220-210456`. Usar `Run-Stability.ps1 -Startup compat -Serial 192.168.4.8:5556` com e sem `-ArcUpload`.

| Mediana | Arc | Faixas de 1 MiB |
| --- | ---: | ---: |
| sprites.png | 1.174 ms | 37 ms |
| sprites2.png | 10 ms | 6 ms |
| sprites3.png | 12 ms | 13 ms |
| sprites4.png | 24 ms | 29 ms |
| sprites5.png | 6 ms | 17 ms |
| Envio das cinco páginas | 1.226 ms | 108 ms |
| Atlas completo | 1.439 ms | 264 ms |
| Abertura até primeira interface | 5.734 ms | 4.280 ms |
| Pico residente | 409,3 MiB | 372,9 MiB |

O envio caiu 91,2% e o tempo até a interface caiu 25,4%. A primeira página explica o ganho. Três páginas ficaram mais lentas. A mediana do total é calculada por execução, independentemente das medianas individuais. Os ganhos se referem ao emulador avaliado.

- [x] Cinco aberturas pelo menu aprovadas, com quadro máximo de 42,36 ms (`run-20261220-210514`). O pico anterior de 111,95 ms não se repetiu nessa série.
- [x] Mapa solicitado após 252 ms na campanha, com três entregas em 78 s (`run-20261220-210604`). Inspeção visual por amostragem do menu, dos planetas e da fábrica.
- [ ] Comparar em ARM64 físico, incluindo consumo de memória e integridade visual.

#### Faixas apenas na primeira página do atlas · semana 13

- [x] Selecionar `sprites/sprites.png` pelo caminho exato no teste. Preservar a preparação antecipada das duas páginas maiores e o envio normal do Arc nas páginas 2 a 5.
- [x] Aprovar 109 testes JVM em 23 suítes e validar 12 inicializações no mesmo APK. Seis pares, invertendo a ordem a cada par, no BlueStacks x86_64 em 20/12/2026 (`192.168.4.8:5556`). Logs de `run-20261220-215044` até `run-20261220-215331`. Cada execução registrou cinco páginas e duas imagens antecipadas.

| Mediana | Faixas em todas | Só na primeira |
| --- | ---: | ---: |
| sprites.png | 37 ms | 37 ms |
| sprites4.png | 29,5 ms | 1.115,5 ms |
| Envio total | 97,5 ms | 1.190 ms |
| Atlas | 267,5 ms | 1.391 ms |
| Até a primeira interface | 4.455,5 ms | 5.477,5 ms |

**Decisão** — Descartar o uso exclusivo na primeira página. O envio de `sprites4.png` demorou de 953 a 1.152 ms nas seis tentativas. Ambas as páginas de 4096 × 4096 precisam de faixas neste emulador.

- [x] Comparar duas e cinco páginas no APK final. Os 110 testes JVM passaram em 23 suítes, incluindo a seleção de ambas as páginas grandes. Quatro pares com ordem invertida a cada par, de `run-20261220-220517` até `run-20261220-220658`. A recompilação separa esta série da anterior.

| Mediana | Faixas em todas | Apenas nas duas grandes |
| --- | ---: | ---: |
| Envio total | 99 ms | 94 ms |
| Atlas | 251,5 ms | 253 ms |
| Até a primeira interface | 4.314 ms | 4.547 ms |

Manter faixas nas cinco páginas em aparelhos elegíveis. A redução de 5 ms no envio isolado não se traduziu em ganho no atlas ou na abertura. Uma execução adicional no APK final com faixas só na primeira página confirmou a pausa de 1.145 ms em `sprites4.png` (`run-20261220-220720`).

Para reproduzir, usar `tests/adb/stability/Run-Stability.ps1 -Startup compat -Serial 192.168.4.8:5556`. O parâmetro `-AtlasRows` aceita `allPages` (padrão), `firstPage` ou `largePages` no APK isolado. Usar `-ArcUpload` separadamente para desligar as faixas. A compilação de estabilidade usa cache próprio do Gradle para evitar interferência de outros builds.

- [x] Validar o padrão final com cinco aberturas do mapa pelo menu (máximo de 62,39 ms em `run-20261220-220740`) e campanha com mapa solicitado após 253 ms e três entregas em 78 s (`run-20261220-220825`). Inspeção visual de Quatia e da fábrica.
- [ ] Repetir a comparação em ARM64 físico antes de generalizar o resultado do emulador.

#### Pico de 62,39 ms na abertura pelo menu · semana 13

- [x] Revisar `run-20261220-220740`. A janela de cinco segundos teve um quadro de 62,39 ms e p99 de 7,4 ms. Os tempos iniciais incluíram 7,92 ms na abertura, 16,32 ms nos corpos opacos, 9,57 ms na passagem transparente e 14,05 ms no portal. O registro antigo não identifica qual quadro atingiu o máximo.
- [x] Repetir três vezes antes da intervenção em `192.168.4.8:5556`. Máximos de 55,34, 44,97 e 46,33 ms na visão geral. Os três percursos de cinco telas passaram.
- [x] Adicionar `menuFrame` ao ensaio isolado. `firstMs` mede o primeiro intervalo após o pedido. `worstAtMs` indica o início do maior intervalo. `menuMapReady` indica a conclusão das passagens antecipadas.
- [x] Distribuir os primeiros desenhos da estrela, de Quatia, da coroa e do portal em atualizações separadas no menu Android. Usar câmera própria e alvo temporário de 16 × 16, sem disparar eventos do mapa. Respeitar intervalo mínimo de 50 ms entre etapas e liberar o alvo ao concluir ou interromper. O jogador pode abrir o mapa durante a preparação.
- [x] Compilar o APK isolado e conferir 111 testes JVM em 23 suítes, sem falhas nem exclusões. O teste novo cobre o intervalo e o término das etapas. O empacotamento passou a usar `android/build-stability-p9-menu-passes` após falha no ZIP incremental.
- [x] Comparar no mesmo APK com `-MenuMap` e com `-MenuMap -ColdMenu`, que desliga somente as novas passagens. Quatro pares com ordem invertida a cada par. Oito percursos aprovados, totalizando 40 janelas de cinco segundos. Verificação visual por amostragem do menu e de Quatia.

**20/12/2026 · BlueStacks Android 9 x86_64** — Logs em `android/build/stability-p9`, de `run-20261220-223342` até `run-20261220-223943`. O ensaio chama a ação do menu sem simular toques. Em todos os percursos o maior intervalo da visão geral foi o primeiro. A preparação terminou antes da abertura nas quatro execuções com a mudança.

| Medida em ms | Controle | Com preparação |
| --- | ---: | ---: |
| Primeiro intervalo, mediana | 45,67 | 22,25 |
| Maior intervalo na visão geral | 51,03 | 27,60 |
| Corpos opacos, mediana | 15,57 | 4,41 |
| Passagem transparente, mediana | 8,01 | 4,14 |
| Portal, mediana | 6,11 | 0,53 |
| Preparação por atualização, mediana dos máximos | 6,92 | 16,57 |
| Preparação por atualização, máximo absoluto | 7,78 | 36,62 |

A mediana do primeiro intervalo caiu 51,3%. O pico histórico de 62,39 ms não se repetiu, inclusive no controle. O ganho tem custo antes da abertura. A preparação síncrona mede apenas o trabalho de `MenuPreparation.update`, sem o restante do quadro ou a conclusão da GPU. O pior valor de 36,62 ms ocorreu na primeira execução. Nas outras três ficou entre 16,05 e 16,57 ms.

- [x] Validar campanha com `-Immediate` em `run-20261220-224034`. Mapa solicitado após 251 ms e três entregas concluídas em 78 s. Esse teste não cobre a abertura antecipada pelo menu.
- [ ] Repetir a abertura pelo menu durante a preparação e em ARM64 físico.

#### Pico de 36,62 ms durante a preparação do mapa · semana 13

- [x] Instrumentar os máximos síncronos por etapa em `MenuPrepTimes`. O APK isolado informa `menuPrepUs` em microssegundos e mantém `menuPrepMaxMs` em milissegundos. O registro histórico de 36,62 ms não discrimina a etapa responsável.
- [x] Separar a criação do alvo, a construção das duas malhas distantes, os desenhos da estrela, de Quatia e da coroa, o anel, a energia do portal e a liberação do alvo. As nove etapas são espaçadas por pelo menos 50 ms. Isso amplia a duração mínima de 150 para 400 ms, sem impedir a abertura manual.
- [x] Manter a sequência anterior de quatro etapas para comparação com `-MenuMap -GroupedMenu`. A opção `-ColdMenu` continua desativando as passagens fora da tela.
- [x] Compilação e 113 testes JVM aprovados em 23 suítes, sem falhas ou exclusões. Cobertura da sequência agrupada, do intervalo entre etapas, da conclusão e da limpeza dos máximos.
- [x] Comparar quatro pares no mesmo APK, invertendo a ordem a cada par. Oito percursos aprovados em 40 janelas de cinco segundos, com preparação concluída antes da abertura. Inspeção visual da estrela, de Quatia e do portal na visão geral.

**20/12/2026 · BlueStacks Android 9 x86_64 · 192.168.4.8:5556**

Executar `tests/adb/stability/Run-Stability.ps1 -MenuMap -Cycles 1 -Serial 192.168.4.8:5556` com e sem `-GroupedMenu`. Logs em `android/build/stability-p9`, de `run-20261220-225753` até `run-20261220-230339`.

| Medida em ms | Quatro etapas | Nove etapas |
| --- | ---: | ---: |
| Mediana dos máximos por execução | 14,72 | 8,33 |
| Maior atualização de preparação | 15,20 | 10,36 |
| Primeiro intervalo do mapa, mediana | 23,33 | 21,79 |
| Maior intervalo da visão geral | 24,98 | 23,41 |

Nas quatro execuções de controle, a atualização que criava o alvo e construía e desenhava a estrela foi a mais cara (13,30 a 15,20 ms). Separadas, a malha da estrela e sua renderização tiveram medianas de 6,24 e 1,17 ms. O maior custo individual da nova sequência foi a energia do portal, com 10,36 ms. A mediana dos picos caiu 43,5%. A medição cobre o trabalho síncrono da preparação e exclui o restante do quadro e a conclusão da GPU. O pico histórico de 36,62 ms não reapareceu em nenhum grupo. Sua causa exata permanece indeterminada.

- [x] Validar a campanha com `-Immediate` em `run-20261220-230433`. Solicitação do mapa após 257 ms e três entregas concluídas em 78 s.
- [ ] Validar uma abertura pelo menu dentro dos primeiros 400 ms das passagens e repetir em ARM64 físico.




**Como gerar a comparação local**

Preparar um CSV com uma linha por instalação observada continuamente, sem nomes de jogadores. Cada linha indica um código local único, o caminho do relatório relativo ao CSV e o instante até o qual a observação está confirmada. Excluir amostras com interrupção das métricas. O arquivo de eventos sozinho não permite distinguir desativação de ausência de retorno.

```csv
sample,report,observed_until
A01,A01/local-funnel.properties,2026-12-19T00:00:00Z
A02,A02/local-funnel.properties,2026-12-19T00:00:00Z
```

Na raiz, separar as amostras por versão e origem e executar `python tools/review_retention.py amostras.csv --version 2.0.1 --source interno` com Python 3.10 ou superior. O resultado em Markdown mostra retornos, elegíveis e taxas por grupo. D0 corresponde à ativação das métricas. D30 só entra após o fim do 30º dia UTC seguinte ao D0. Dias incompletos ficam fora do denominador, mesmo com retorno registrado. Se uma restauração posterior apagou a classificação original, o relatório conta a exclusão separadamente. Os dados representam apenas a amostra observada.

**Leitura dos marcos**

O relatório de retenção aceita arquivos anteriores. Para os marcos acumulados, exige `reviewStart` igual a `D0`. Cada linha conta as instalações que atingiram cada marco até o fim do dia indicado, uma vez por grupo. O denominador das taxas de tutorial, automação e entrega é o total elegível da mesma linha. Depois de uma restauração, os marcos do grupo anterior ficam fora da linha restaurada.

Uma repetição exige duas entregas consecutivas bem-sucedidas com a mesma origem, destino e modalidade durante a mesma execução com métricas ativas. A [sequência](../core/src/orbital/game/metrics/DeliverySequence.java) é descartada ao desligar a coleta, mudar para o grupo restaurado ou reiniciar o processo. O arquivo guarda o primeiro horário, sem identificar os setores. Um bloqueio pode ser resolvido depois. Ele não comprova perda.

Os marcos de contrato distinguem aceite, entrega integral da meta e resgate da recompensa. Contam instalações, sem associar os três eventos a uma única oferta. Interesse na prévia não mede conversão paga. Para reproduzir o cenário isolado, compilar com [Build-Founder.ps1](../tests/adb/founder/Build-Founder.ps1) usando `-Review` e executar [Run-Founder.ps1](../tests/adb/founder/Run-Founder.ps1) com `-Review -Serial 192.168.4.8:5556 -Adb D:/Android/Sdk/platform-tools/adb.exe`. O modo de revisão não abre o checkout.

**Critério de saída** — A operação comercial só avança se a compra sobreviver à restauração de campanha e o reprocessamento não duplicar benefícios. Sem essa evidência, manter a loja em teste.

## 6. Catálogo proposto e limites comerciais

Todos os preços são hipóteses para teste por mercado. O esforço artístico abaixo não inclui a infraestrutura comum de cobrança.

| Produto | Conteúdo e motivação | Brasil / EUA | Risco para grátis | Esforço |
|---|---|---|---|---|
| Pintura | Cor e acabamento pessoais | R$ 4,90 / US$ 0,99 | Muito baixo | Baixo |
| Propulsor | Rastro visível durante viagens | R$ 6,90 / US$ 1,49 | Muito baixo | Baixo |
| Corredor | Pulsos personalizados na rede | R$ 7,90 / US$ 1,99 | Baixo | Médio |
| HUD | Tema e molduras | R$ 9,90 / US$ 1,99 | Baixo | Médio |
| Nave | Modelo e efeitos colecionáveis | R$ 14,90 / US$ 2,99 | Baixo | Médio |
| Estação | Aparência orbital de prestígio | R$ 19,90 / US$ 3,99 | Baixo | Médio |
| Colônia | Conjunto visual de construções | R$ 24,90 / US$ 4,99 | Baixo | Alto |
| Facção | Nave, estação, HUD e propulsor combinados | R$ 39,90 / US$ 7,99 | Baixo | Alto |
| Primeiro Comandante | Pintura, emblema e propulsor de entrada | R$ 9,90 / a definir | Muito baixo | Baixo |
| Fundador | Nave, título, estação e moldura para apoiadores | R$ 29,90 / a definir | Muito baixo | Médio |
| Engenheiro | 15 presets permanentes para organização | R$ 12,90 / a definir | Baixo | Baixo |
| Colecionador | Exposição no hangar e poses de câmera | R$ 14,90 / a definir | Muito baixo | Médio |
| Apoiador Galáctico | Coleção completa e emblema | R$ 49,90 / a definir | Baixo | Alto |
| Clube mensal | Histórico, organização e coleção contínua | R$ 14,90 / US$ 3,99 | Baixo | Alto |
| Passe | 30 marcos cosméticos em 6–8 semanas | R$ 19,90 / US$ 4,99 | Médio | Alto |

### P3 · Após validar retenção e capacidade de produção

- [ ] Testar um único Clube Orbital entre R$ 14,90–24,90 ou US$ 3,99–5,99 por mês. Oferecer histórico de 90 dias em vez de 7, 30 presets em vez de 5, cosmético mensal, filtros salvos e temas de perfil.
- [ ] Preservar cosméticos recebidos e presets permanentes após cancelamento. Arquivar excedentes e permitir escolher os ativos. Testar renovação, expiração e reativação.
- [ ] Prototipar passe com objetivos acumuláveis, trilha gratuita completa, recompensas premium cosméticas e crédito retroativo. Só lançar se houver produção sustentável.

Evitar vender níveis, combustível obrigatório, poder competitivo, vagas de amigos, recuperação de saves, automação integral ou proteção contra perda de progresso. Manter o progresso offline básico gratuito.

## 7. Indicadores de decisão

Metas internas propostas, sem linha de base real. Registrar tamanho da amostra, período, versão e origem dos jogadores. D1, D7 e D30 medem retorno no dia indicado após a primeira sessão.

| Indicador | Inicial | Posterior | Investigar se ficar abaixo |
|---|---:|---:|---|
| Conclusão do tutorial | 65% | 80% | Clareza e controles |
| Primeira automação | 60% | 75% | Extração e construção |
| Primeira entrega | 40% | 60% | Requisitos e interface |
| D1 | 25% | 35% | Primeira conquista e objetivo pendente |
| D7 | 8% | 15% | Contratos e ritmo de evolução |
| D30 | 3% | 7% | Especialização e megaprojetos |
| Sessões sem encerramento inesperado | 99% | 99,7% | Dispositivos e cenas afetadas |
| Pagantes entre ativos mensais | 1% | 3% | Interesse e preço após lançamento |
| Assinantes entre ativos mensais | 0,5% | 2% | Valor recorrente após lançamento |

Meta técnica inicial de 30 FPS estáveis em aparelhos intermediários modestos e 60 FPS quando viável. Reavaliar com medições de bateria e temperatura em sessões de 30–60 min.

## 8. Decisões abertas e escopo adiado

| Decisão pendente | Recomendação inicial | Resolver antes de |
|---|---|---|
| Identidade central | Construção e logística com exploração e combate de apoio | Alterar tutorial |
| Função do inventário global | Projetos estratégicos, mantendo produção local | Alterar frete |
| Prazo para atingir nível 100 | Simular 1 semana, 1, 3 e 6 meses | Rebalancear custos |
| Limite comercial | Cosméticos e organização administrativa | Criar produtos |
| Objetivo em 12 meses | Priorizar comunidade e retenção até medir demanda | Ampliar operação |

Adiar isometria completa, MMO persistente, comércio livre, leilões, agente autônomo pago, expansão ampla do Battle Royale e grandes catálogos de construções. Para B5–B7, começar com desafios e placares, depois projetos assíncronos validados, deixando alianças e comércio para uma etapa posterior.

## Histórico

- **20/12/2026 · Semana 13 · Primeira abertura e viagem** — 91 testes em 21 suítes, sem falhas, erros ou testes ignorados. [ScenePreparationTest](../tests/src/test/java/orbital/graphics/g3d/ScenePreparationTest.java) compara geometria da lua, do planeta e da plataforma entre cálculo direto e paralelo. ADB com três execuções finais aprovadas. Imagens verificadas em `android/build/stability-p9/run-20261220-104802/reviewSceneA.png` e `reviewSceneB.png`. Pacote temporário removido.

- **19/12/2026 · Semana 13 · Regressão** — 84 testes JVM em 18 suítes sem falhas, erros ou testes ignorados, incluindo cinco em CampaignFunnelTest. O teste de prévias percorreu os 209 mapas. A execução da revisão usa saída isolada após falha de limpeza do Gradle no módulo desktop. Os nove testes Python passaram com `python -m unittest discover -s tools -p test_review_retention.py`.

- **19/12/2026 · Semana 13 · ADB** — APK isolado 2.0.1-debug no Android 9 x86_64, `192.168.4.8:5556`. [ReviewCheckpoint](../tests/adb/ReviewCheckpoint.java) validou entrega parcial de 100 e complemento de 200 cobres no contrato de abastecimento. Uma recompensa de 75 chumbos e dois fretes de 10 cobres deixaram 680 cobres na origem e 120 no destino. O segundo resgate foi recusado. A reabertura preservou os horários. O relatório de prévia e interesse foi lido em `android/build/preview-p10/review.properties`. A análise gerou `review.md` no mesmo diretório e excluiu a única instalação dos denominadores porque D0 ainda estava aberto. O executor removeu o pacote temporário.

- **19/12/2026 · Prioridade 10 · Segundo alvo e notificações** — Android 9 x86_64, 1600 × 900, Play Store 55.1.11, ADB `192.168.4.8:5556`. Prévia, registro opcional, persistência, inventário e bloqueio do checkout verificados. O catálogo respondeu sem retornar o produto. Nenhuma cobrança ou concessão. APK isolado removido. Os relatórios apontaram 83 testes JVM em 18 suítes sem falhas ou testes ignorados. Cinco testes Node passaram e o Deno validou as duas funções. As mensagens do Pub/Sub e as respostas do Android Publisher foram simuladas nos testes locais. Não houve implantação remota.

- **18/12/2026 · Prioridade 10 · Google Play Billing 9.2.1** — APK de teste em `192.168.4.56:45349`, Android 14 x86_64, Play Store 52.4.41. Prévia, persistência, inventário e bloqueio do botão verificados. Catálogo indisponível nas três tentativas. Nenhuma transação iniciada. Pacote de teste removido após o ensaio. A execução JVM sem cache passou em 83 testes de 18 suítes, sem falhas ou testes ignorados. Três testes Node passaram com PGlite e respostas simuladas, incluindo rejeição de contas e produtos indevidos. O Deno validou os tipos da função, sem implantação no Supabase.

- **18/12/2026 · Prioridade 10 · ADB** — PASS no alvo `192.168.4.56:45349`. Sem registro com métricas desativadas. Com a opção ativa, o evento de prévia precedeu o de interesse. O primeiro ensaio revelou que a tela voltava a oferecer o botão após reiniciar. Após a correção, o horário persistiu e a captura confirmou o agradecimento. O executor removeu `com.orbital.peterson.foundertest`. Não houve transação.
- **18/12/2026 · Prioridade 10 · JVM e backend** — 83 testes em 18 suítes sem falhas ou testes ignorados. Um teste adicional em Node e PGlite verificou permissão, identidade, pendência, confirmação com falha e repetição, cancelamento, reenvio tardio e nova compra com outro token. Sem implantação remota ou acesso a recibos reais.

- **18/12/2026 · Prioridade 9 · ADB** — Referência de 30 min 01 s, comparação de 5 min e repetição final de 30 min 01 s em `192.168.4.56:45349`. Os três testes terminaram com PASS, 117 entregas verificadas no total e remoção do pacote isolado. Resultados na Semana 1.

- **18/12/2026 · Prioridade 9 · JVM** — 82 testes em 18 suítes, sem falhas ou testes ignorados. [MapPreviewStabilityTest](../tests/src/test/java/MapPreviewStabilityTest.java) reproduziu 57 falhas em 209 mapas. Após ler somente os dados comuns das construções nas prévias, incluindo o formato antigo de Canyon, todas as miniaturas foram geradas. A leitura completa dos saves continua no caminho normal. [StabilityProbeTest](../tests/src/test/java/StabilityProbeTest.java) cobre os tempos e [VoyageGeometryTest](../tests/src/test/java/orbital/graphics/g3d/VoyageGeometryTest.java) verifica os índices e o limite do cache.

- **18/12/2026 · Prioridade 8 · ADB** — [ContractsCheckpoint](../tests/adb/ContractsCheckpoint.java) em pacote isolado no BlueStacks x86_64, `192.168.4.8:5556`. O cenário abriu o Comando Planetário de Quatia e os contratos foram operados por toques. O primeiro processo entregou 50 de cobre e 50 de chumbo. O segundo restaurou as duas entregas e antecipou apenas o início de Urgência para simular vencimento. Recuperar devolveu os 50 de chumbo. Após nova tentativa, as três metas e resgates foram concluídos. No terceiro processo, os três recibos continuaram marcados e o saldo de cobre / chumbo / grafite passou de 500 / 200 / 100 iniciais a 500 / 125 / 0 finais, global zero. O cenário recriou o mapa de teste e recarregou os dados persistidos do setor. Sem autenticação Play Games, aparelho ARM ou medição de D7 e D30.

- **18/12/2026 · Prioridade 8 · JVM** — 76 testes em 15 suítes, sem falhas ou testes ignorados. [LocalContractTest](../tests/src/test/java/LocalContractTest.java) cobre entrega parcial, restauração, bloqueios de saldo e capacidade, relógio recuado, prazo exato, recuperação parcial, nova tentativa e resgate único. [CampaignCloudTest](../tests/src/test/java/CampaignCloudTest.java) restaura duas vezes uma cópia local com progresso e recibo, aceita o formato antigo sem contratos e rejeita um resgate sem meta cumprida.

- **18/12/2026 · Prioridade 7 · Visual** — A primeira versão do indicador não ficou legível no mapa. Após desenhar acima do bloco com fundo escuro, o cenário `visual` exibiu 1, 2, 10 e 20 segmentos nas quatro brocas dos níveis 5, 10, 50 e 100. As 14 suítes voltaram a passar na compilação final. Validação restrita ao BlueStacks x86_64, sem medição de D7 ou abandono em jogadores reais.

- **18/12/2026 · Prioridade 7 · ADB** — [EvolutionCheckpoint](../tests/adb/EvolutionCheckpoint.java) abriu a lista de evolução em um mundo de teste no BlueStacks x86_64 em `192.168.4.8:5556`. Os toques na lista, prévia e confirmação foram feitos via ADB. Com 1 de cobre, o lote de duas Duo ficou desabilitado. Com 1.000, o início debitou 526 e manteve 474 até o fim. As duas torres concluíram os níveis 2, 3, 4 e 5 após 3,5, 7,5, 12 e 17 segundos. O próximo botão passou ao nível 10. A prévia da Broca Planetária de 9 para 10 exibiu 7,5 s, quatro recursos e recarga de 90 para 101. A retomada de save foi exercitada na JVM.

- **18/12/2026 · Prioridade 7 · JVM** — 71 testes em 14 suítes, sem falhas ou testes ignorados. [EvolutionBatchTest](../tests/src/test/java/EvolutionBatchTest.java) simula os seis marcos, verifica grupo misto, saldo insuficiente, confirmação repetida, orçamento desatualizado, salvamento durante o nível 2, retomada sem novo débito, liberação de Lúmen e Gargântua nos níveis concluídos 2 e 3 e recarga real de depósito com limite.

- **18/12/2026 · Prioridade 6 · Entrega automática** — Na compilação final, o cenário `ui-route` retomou a campanha após o envio pelo painel. A construção atualizou a seleção de carga para 900 de cobre. A viagem pelo corredor levou 12,03 s para 12 s previstos. Após reiniciar, `inspect` confirmou origem / trânsito / destino em 400 / 0 / 600, tanque 91, corredor mantido, um recibo e global zero. No cenário `ui-empty`, a reabertura mostrou 8 de combustível recuperados sem envio. O teste usa [FreightCheckpoint](../tests/adb/FreightCheckpoint.java) e [FreightUiCheckpoint](../tests/adb/FreightUiCheckpoint.java) em APK isolado. A distância interplanetária foi testada na JVM. Faltam validação em ARM, medição de reutilização e testes de trajetórias sobrepostas no mapa.

- **18/12/2026 · Prioridade 6 · ADB** — BlueStacks x86_64 em `192.168.4.8:5556`, pacote separado, dois setores de Lúmen. Com tanque vazio, as duas opções de envio ficaram bloqueadas. A tela passou de 0 a 1 de combustível sem viagem. Para 500 de cobre, a direta indicou 153 u / 16 s / 12 de combustível, a econômica 184 u / 19 s / 10 e o corredor 115 u / 12 s / 9. Construir consumiu 100 de cobre. Após reiniciar com a campanha pausada, a viagem manteve corredor, distância e combustível. A tentativa de entrega pelo teste gerou um recibo, com 400 na origem, 600 no destino e inventário global inalterado.

- **18/12/2026 · Prioridade 6 · JVM** — 63 testes em 11 suítes, sem falhas ou testes ignorados. [FreightRecoveryTest](../tests/src/test/java/FreightRecoveryTest.java) verifica a cobrança sobre a carga real, envio duplicado recusado, recarga local, comparação interplanetária e corredor unidirecional persistente com desconto único. [CampaignCloudTest](../tests/src/test/java/CampaignCloudTest.java) verifica o tanque de saves antigos, rejeição de saldo acima de 100 e restauração local repetida de combustível, corredor e viagem.

- **18/12/2026 · Prioridade 5 · ADB** — BlueStacks x86_64 em `192.168.4.8:5556`, pacote isolado. A primeira tentativa encontrou a central sem entidade. Após a correção, o cenário acionou `CommandBuild.tapped()` em campanha pausada e os botões foram tocados via ADB. O painel e a viagem 3D mostraram déficits de 250 no destino e 50 na origem. O botão desabilitado não abriu a confirmação. Com espaço na origem, cancelar manteve 700 / 300 / 100 (origem / trânsito / destino). Confirmar a devolução de 300 de cobre para Lúmen #0 resultou em 1.000 / 0 / 100, inclusive após reiniciar o processo, sem pendência e sem mudança no inventário global. A seleção manual da central no mapa e aparelho ARM não foram testados.

- **18/12/2026 · Prioridade 5 · JVM** — 59 testes em 11 suítes, sem falhas ou testes ignorados. [FreightRecoveryTest](../tests/src/test/java/FreightRecoveryTest.java) cobre a capacidade exata, o déficit de uma unidade, a falta simultânea de espaço, a base ausente e a distinção entre destino perdido e carga inválida.

- **18/12/2026 · Prioridade 4** — 55 testes passaram em 11 suítes, incluindo 13 de retorno offline. No BlueStacks x86_64 via ADB em `192.168.4.8:5556`, o pacote isolado simulou 12 h de ausência com 4 h de produção. Entraram 100 de cobre e 720 de chumbo. O botão selecionou Lúmen #1 no mapa (14.300 unidades sem espaço contra 3.600 em Quatia #0). Com ambos os estoques cheios, o aviso apareceu mesmo sem entrada. Na reabertura imediata, o aviso não se repetiu e os saldos permaneceram iguais. Ainda faltam medir D1 em uso real e validar em aparelho ARM.

| Revisão | Evidência | Resultado |
|---|---|---|
| Inicial | Leitura dos arquivos vinculados | Inventário técnico e propostas registrados. Validações operacionais permanecem abertas. |
| P0 nº 3 · ADB · 17/12/2026 | [FreightCheckpoint](../tests/adb/FreightCheckpoint.java) no BlueStacks x86_64, pacote de teste isolado e removido após validação | 13 processos na repetição final com dois saves de Lumen. Origem / trânsito / destino passaram de 1.000 / 0 / 100 a 700 / 300 / 100 e 700 / 0 / 400. Duas tentativas de concluir a viagem mantiveram um único recibo no destino. Segundo envio bloqueado em 400 / 300 / 400 e devolvido para 700 / 0 / 400. Total 1.100, inventário global inalterado. O teste forçou a persistência entre crédito e baixa e encerrou o processo entre etapas. Não simulou falha física durante a escrita nem autenticação externa. |
| P0 nº 3 · JVM | [FreightRecoveryTest](../tests/src/test/java/FreightRecoveryTest.java), [FreightTripTest](../tests/src/test/java/FreightTripTest.java) e [CampaignCloudTest](../tests/src/test/java/CampaignCloudTest.java) | 42 testes em 9 suítes, sem falhas ou pulos após a correção da substituição de arquivo existente no Windows. A seleção de inventários foi exercitada com snapshots locais. |
| P0 nº 2 · 17/12/2026 | 44 testes JVM em 9 suítes, incluindo QuatiaMilestonesTest e DrillModuleTest. Nenhuma falha ou teste ignorado. | BlueStacks x86_64, 1600 × 900, instalação isolada. Mapa Estelar destacado, pouso sem login, movimento, mineração contínua e crédito de cobre observados (100 → 117). O guia apresentou Gier e fila vazia, retomou no mesmo ponto após reinício e permitiu avançar ou pular. O teste automatizado não mede o tempo de aprendizado de iniciantes. |
| P0 nº 1 · ADB · 17/12/2026 | BlueStacks, pacote isolado com ponte EOS pré-compilada | Após pular, somente o início foi registrado. Ao refazer o guia, o horário inicial permaneceu e foram adicionados conclusão e lançamento. Capturas do relatório antes e depois do reinício e após desativar e reativar tiveram SHA-256 idêntico. Pacote de teste removido. |
| P0 nº 1 · 17/12/2026 | [CampaignFunnelTest](../tests/src/test/java/CampaignFunnelTest.java) e [ColonyNetworkTest](../tests/src/test/java/ColonyNetworkTest.java) | 32 testes JVM em 7 suítes, sem falhas ou pulos. Inclui 3 testes do funil com relógio simulado, reabertura, mudança de grupo, coleta desativada, depósito manual, esteira e frete bloqueado seguido de entrega. Estoques, custo, duração e desbloqueio comparados nos cenários de teste. Validação em Android e agregação externa permanecem fora desta execução. |
