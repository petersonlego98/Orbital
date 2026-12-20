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
- [x] Validar o diálogo no APK isolado em x86_64 com métricas desligadas e ligadas. Após o primeiro toque, o agradecimento permanece ao reabrir na mesma coorte. Para repetir, executar [Build-Founder.ps1](../tests/adb/founder/Build-Founder.ps1) com as dependências da P9 e [Run-Founder.ps1](../tests/adb/founder/Run-Founder.ps1) com `-Serial ENDEREÇO -Adb CAMINHO_DO_ADB` no PowerShell 7.4 ou superior, em 1600 × 900 com escala padrão. O teste abre diretamente o diálogo e grava capturas em `android/build/preview-p10`.
- [ ] Validar interesse com jogadores e concluir os critérios P0. Para o pacote permanente, usar produto único sem assinatura. Manter a venda desativada.
- [x] Incluir [Billing 9.2.1](https://developer.android.com/google/play/billing/release-notes) apenas no debug com `-PfounderProbe`. O [cliente Android](../tests/adb/founder/billing/FounderBilling.java) consulta compras ao abrir, retomar ou restaurar. O catálogo fornece preço e oferta. A compra exige ação manual e sessão autorizada. O aplicativo não concede benefícios nem consome o produto.
- [x] Preparar a [função de teste](../supabase/functions/founder-test/index.ts) com autenticação por ID token do Google, lista de contas de teste permitidas e credenciais do Android Publisher exclusivas do servidor. A conta vinculada ao pedido deriva do identificador autenticado. O pacote fixo é `com.orbital.peterson.foundertest` e o produto único de teste adotado é `founder_test`. A consulta de propriedade local do servidor impede uma segunda compra quando existe concessão sem recibo disponível para revalidação.
- [ ] Confirmar pacote, cadastrar produto, configurar [testadores de licença](https://developer.android.com/google/play/billing/test) e credenciais. Validar confirmação e reenvio em sandbox.
- [x] Implementar [notificações de teste](../supabase/functions/founder-notifications/handler.mjs) para compra, cancelamento e reembolso. O servidor consulta o Android Publisher novamente e solicita reentrega pelo Pub/Sub quando a confirmação falha ou o cancelamento ainda não aparece. Cinco testes locais em Node passaram, incluindo simulações de mensagens duplicadas, atrasadas e de origem não autorizada com banco PGlite.
- [ ] Configurar push autenticado, tentativas e fila de mensagens não processadas em ambiente remoto. Validar com uma compra licenciada e um reembolso real de teste.
- [ ] Aplicar a migração apenas em ambiente de teste autorizado e validar o ciclo real de compra e recuperação com saves restaurados e dois aparelhos.

- [x] Consultar o inventário pelo SDK no ADB e verificar o bloqueio da compra quando o catálogo falha. A consulta retornou `inventory=0` (código de sucesso, não uma quantidade de compras). A captura `android/build/preview-p10/billing.png` mostra o botão desativado.
- [x] Repetir em 19/12/2026 no ADB autorizado `192.168.4.8:5556`. No Android 9 o executor passou a transferir o APK antes de instalar. O Google Play respondeu `inventory=0` e `catalog=0 found=0`, com [PRODUCT_NOT_FOUND (3)](https://developer.android.com/reference/com/android/billingclient/api/UnfetchedProduct.StatusCode) para `founder_test`. Conferir cadastro e disponibilidade do produto para o pacote `com.orbital.peterson.foundertest` e para a conta licenciada. O pacote do aplicativo principal é diferente.
- [ ] Obter `catalog=0` com `found=1`, conferir oferta e preço localizado. Em 18/12/2026 as três consultas do ensaio final retornaram [SERVICE_UNAVAILABLE (2)](https://developer.android.com/google/play/billing/errors), inclusive após 1,5 s e 3 s de espera. O código não identifica a causa nem confirma a existência do produto. Permanecem pendentes compra licenciada, validação remota, confirmação, reembolso e restauração reais.

A primeira compilação pode usar `Build-Founder.ps1 -Online` para baixar as dependências. O executor automatizado não envia credenciais nem inicia checkout. Para um ensaio autorizado com conta licenciada, consultar o [roteiro de teste](../tests/adb/founder/README.md).

#### Retomar a configuração do Supabase · pendente em 19/12/2026

O Firefox estava aberto no Supabase. O controle do computador encerrou a sessão porque não conseguiu aplicar a política de URLs nesse navegador. O projeto não foi confirmado e nenhuma configuração remota foi alterada nessa tentativa.

1. [ ] Abrir o painel autenticado em navegador compatível, por exemplo Chrome ou Edge. Confirmar a organização, a referência e o ambiente de teste do Orbital antes de gravar. Não usar o projeto de produção.
2. [ ] Conferir o histórico de migrações. Se ainda faltar, aplicar [a migração de recibos](../supabase/migrations/20261218000000_founder_test.sql). Verificar que clientes comuns não acessam a tabela nem executam as funções de concessão.
3. [ ] Seguir o [roteiro do Fundador](../tests/adb/founder/README.md) para configurar segredos somente no servidor, publicar `founder-test` e `founder-notifications` e vincular o push autenticado. Não registrar valores de segredos no plano.
4. [ ] Confirmar rejeição de chamadas sem autorização e resposta 204 ao diagnóstico autenticado sem alteração de recibos. Registrar data, ambiente e resultados. A disponibilidade de `founder_test` no Play Console continua sendo uma pendência separada.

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
| Prévia e conversão | O roteiro acionou o botão de interesse. Na prioridade 10 o catálogo retornou produto ausente. | Medir interesse espontâneo e validar recibos, reembolso e restauração antes de considerar venda. |

#### Pausas na primeira abertura do mapa e na primeira viagem

No cenário da prioridade 9 em Lúmen, o diálogo abriu em 4,71 ms na referência. O primeiro desenho dos corpos levou 54,73 ms e a passagem transparente, incluindo atmosfera, grade e efeitos, levou 34,36 ms. O portal não apareceu nesse recorte. Na viagem, a carga inicial dos modelos levou 35,73 ms e a criação do terreno, 32,89 ms. Esses tempos de CPU são partes do intervalo entre quadros.

[ScenePreparation](../core/src/orbital/graphics/g3d/ScenePreparation.java) começa após 750 ms no planeta da campanha. Calcula a geometria da lua ou do planeta e o relevo de partida em segundo plano com dados separados. O desenho aproveita o resultado se ele já estiver pronto e corresponder à malha atual. Se o mapa interativo abrir antes desse prazo, [CampaignGeometry](../core/src/orbital/graphics/g3d/CampaignGeometry.java) antecipa o cálculo para a malha atual. O mapa usa a malha leve até o resultado ficar pronto, sem aguardar a tarefa na thread gráfica. Uma troca de planeta descarta o resultado anterior. Outras malhas e falhas do executor mantêm o caminho direto. A thread gráfica distribui as texturas, modelos e shaders em sete etapas separadas por pelo menos 200 ms.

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

- [x] Medir e corrigir a abertura imediata da campanha em Lúmen no ADB `192.168.4.8:5556` em 20/12/2026. Na compilação isolada, a saída de core e annotations fica em `build-stability-p9-cold-scenes` para preservar a profundidade de diretórios esperada pelo gerador de recursos. Passaram 92 testes JVM em 21 suítes, incluindo pedido único, consumo, descarte e executor indisponível.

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
- [x] Iniciar a decodificação da rocha em segundo plano ao entrar na campanha. A estrela aproveita a imagem pronta sem aguardar a tarefa. Se ela ainda não estiver disponível, o carregamento direto mantém o efeito. O shader da coroa só é criado ao desenhar uma estrela. A criação das texturas permanece na thread gráfica.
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

Nas três repetições, `coronaDecoded=true` confirmou o uso da imagem decodificada. A passagem transparente caiu 24% e o pico do mapa caiu 18% em relação à referência instrumentada. A maior diferença veio dos efeitos. A grade variou inclusive acima da referência. A mediana do pico da primeira viagem subiu de 30,99 para 34,51 ms na comparação com a referência única. Repetir essa medição antes de atribuir a variação ao ajuste. A captura 114201 mostrou a grade e o destaque de setor em Lúmen e a atmosfera de Quatia ao fundo.

- [x] Controle 114720 após 22 s de fábrica. A textura já estava na GPU, portanto o desenho não precisou consumir a decodificação pendente (`coronaDecoded=false`). A passagem transparente levou 19,18 ms, o pico do mapa foi 37,10 ms e o da primeira viagem foi 32,58 ms. O mapa abriu sem quadros leves. As quatro execuções corrigidas completaram 12 entregas e 17 janelas sem intervalo de 100 ms ou mais. O pacote isolado foi removido.

- [ ] Medir a entrada pelo menu, outros planetas e ARM64 físico. Revisar o custo restante dos efeitos e do modelo de carga se os picos persistirem.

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
