# Orbital — Plano de produto e execução em 90 dias

> Os endereços da faixa `192.0.2.0/24` são exemplos. Em PowerShell, defina `$env:ORBITAL_ADB_DEVICE` com o endereço e a porta do aparelho de teste.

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

### Quadro de resultados pendentes · 28/12/2026

As 35 caixas abertas do plano estão agrupadas abaixo por resultado esperado. A contagem exclui a legenda e inclui propostas futuras.

| Frente | Situação | Resultado que falta registrar |
|---|---|---|
| 10 · Integração comercial | Vendas bloqueadas. Verificação sem titularidade aprovada no Moto G34 por USB na 3.0.5. | Validar a ativação e a revogação com recibo elegível e a prévia fechada. |
| 10 · Interesse e liberação | Depende de jogadores e dos critérios P0 | Medir interesse pela prévia de nave, propulsor e emblema, conferir equivalência visual e de atributos e decidir sobre a oferta. |
| 1 e 2 · Medição e início | Dados reais pendentes | Conferir eventos e pesquisa ativa em tela pequena ARM64. Observar iniciantes sem ajuda e medir extração em 90 s, automação em 5 min e primeira entrega em 10 min. |
| 3 · Campanha | Parte da sincronização já exercitada | Verificar conflito em dois aparelhos, escolha e backup das cópias, restauração confirmada e exclusão local preservando a nuvem. |
| 4 a 6 · Expedição e frete | Interface e economia | Validar legibilidade e toque, definir gastos locais e globais, testar colônias complementares e selecionar rotas sobrepostas. |
| 7 e 8 · Progressão e objetivos | Experimentos propostos | Avaliar contratos semanais, projeto orbital em cinco fases, expedições de 5, 15 e 30 min e desafio de eficiência com contribuições validadas. |
| Semanas 9 e 10 · Apresentação | Experimentos propostos | Conferir identidade visual e licenças, avaliar áudio em sessão longa e preparar demonstrações sem HUD. |
| 9 · Estabilidade Android | Medições físicas pendentes | Medir consumo e temperatura por 30–60 min sem carregador, memória gráfica, inicialização, atlas e abertura do mapa durante a preparação. Investigar picos e a falha intermitente de janela acelerada. |
| Semana 13 · Revisão | Depende de uso real | Comparar grupos com a mesma idade em D1, D7 e D30 e reunir perdas, estabilidade, rotas, contratos, prévias e conversão para rever a decisão de produto. |
| Catálogo futuro | Opcional | Avaliar Clube Orbital, ciclo de assinatura e passe somente após validar demanda e capacidade de produção. |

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

**Referência de 18/12/2026** · APK isolado 2.0.1-debug (201), Android 14 x86_64, 1600 × 900, ADB `192.0.2.10:45349`. A execução `run-20261218-135835` já incluía a liberação dos recursos 3D. Durou 1.801 s com 18 ciclos e 54 entregas verificadas. O PSS amostrado começou em 175.210 KB, atingiu 190.249 KB e terminou em 166.872 KB. A tela de login do Play Games interferiu no tempo até o carregamento. O Android registrou 3.266 ms para iniciar a atividade. O alvo permaneceu ligado à energia, com bateria em 85%, leitura de 35 °C e estado térmico 0. A identificação do modelo divergiu da impressão digital do sistema. A validação de autonomia em ARM físico continua pendente.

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
- [x] Testar recusa imediata, compra pendente com aprovação lenta, confirmação, reenvio e reembolso do pacote Fundador em ambiente de teste.
- [x] Recuperar o Pacote Fundador após reinstalação limpa da versão 204 no mesmo aparelho.
- [x] Recuperar a compra no segundo aparelho com a mesma conta, sem importar a campanha.
- [x] Verificar a titularidade após restaurar uma campanha de teste no segundo aparelho.
- [x] Confirmar a titularidade após sincronizar Quatia 0 pelo Play Games no Moto G34 5G.
- [x] Alternar o login Google do Fundador no Moto G34 5G e verificar que a segunda conta não recebe o pacote nem um novo recibo.
- [x] Distinguir recibo de outra conta de falhas temporárias no servidor e no código do aplicativo de teste.
- [x] Validar na versão interna 205 a troca de conta com o recibo de teste existente, a mensagem de divergência e o retorno à conta compradora sem nova compra.
- [x] Validar a falha de comunicação sem internet e o reconhecimento automático do Pacote Fundador após reconectar o Moto G34 5G.
- [x] Abrir a versão 205 sem internet após encerrar o processo e verificar a recuperação do pacote após reconexão e novo login.
- [x] Implementar a recuperação do login Google no painel do Fundador e testar as decisões de sessão e os pedidos de credenciais pelo ADB.
- [x] Validar na versão interna 206 a recuperação após reiniciar o jogo com e sem internet, com escolha da conta e retorno de `VERIFIED` pelo Supabase.
- [x] Validar o botão **Trocar conta Google** na versão 206 e o retorno à conta compradora sem reiniciar o jogo.
- [x] Validar o adiamento do login em segundo plano e o cancelamento da espera ao fechar o painel offline na versão 206.
- [x] Testar o login sem interação com uma única conta elegível na versão 206.
  - Na verificação inicial de 27/12/2026 no Moto G34 5G, a versão 206 iniciou `SESSION_RECOVER` às 22h40min10s. O Google ainda ofereceu duas contas autorizadas. A seleção manual da compradora retornou `VERIFIED` às 22h40min37s. Esse resultado não valida o cenário de conta única.
- [x] Abrir a versão 206 sem internet e confirmar a recuperação automática do login e do pacote após reconectar, com apenas a conta compradora autorizada.

**Prioridade 10 · Pacote Fundador em teste**

- [x] Criar em 28/12/2026 a conta de serviço comercial `orbital-founder-commercial@orbital-play-games.iam.gserviceaccount.com`. A função `founder` publicada em `orbital-cloud-sync` [confere a identidade da credencial](../supabase/functions/founder/credential.mjs) antes de solicitar um token. A credencial de testes é rejeitada. A trava de vendas permanece ativa.
  - Após o cadastro manual da chave em 28/12/2026, confirmamos o segredo em `orbital-cloud-sync` e a proteção `iam.disableServiceAccountKeyCreation` aplicada. O Google emitiu tokens OAuth para a conta comercial nas duas verificações com funções temporárias restritas, removidas após o uso.
  - Em 28/12/2026 às 16h56, após salvar o acesso ao Orbital principal, duas consultas pelo Supabase confirmaram a mudança no catálogo de `com.orbital.peterson`. A listagem passou de 403 para 204 (sem conteúdo) e a consulta direta de `founder_pack` passou de 403 para 404 (produto não encontrado). Nenhum produto foi criado ou ativado.
  - Às 16h56, as consultas de compras anuladas e ProductPurchaseV2 com token fictício retornaram 401 `permissionDenied`. A verificação das 17h30 abaixo substitui esse diagnóstico.
  - 15 testes locais passaram. A sonda ADB em `$env:ORBITAL_ADB_DEVICE` recebeu 403 `SALES_DISABLED` e `owned=false` da função comercial inalterada. Zero recibos no banco. Nenhuma transação.
  - 15 testes Node passaram, incluindo 5 comerciais com dados controlados. Após a publicação, a sonda Android no ADB `$env:ORBITAL_ADB_DEVICE` confirmou HTTP 403, `SALES_DISABLED` e `owned=false`. A consulta ao banco retornou zero recibos. Esse teste verifica o bloqueio antes da autenticação.

- [x] Publicar em 28/12/2026 a [Edge Function founder](../supabase/functions/founder/index.ts) e aplicar o [SQL comercial](../supabase/migrations/20261228000000_founder_commercial.sql) no projeto principal `orbital-cloud-sync`. Aplicação direta via `db query --file`, sem executar as demais migrações. A trava `enabled: false` rejeita POST antes de autenticar, consultar o Google ou escrever no banco. O projeto `orbital-testes` permanece separado.
  - A [validação](../supabase/functions/founder/receipt.mjs) usa o pacote `com.orbital.peterson`, produto cadastrado `founder_pack` e conta derivada do identificador Google validado. Rejeita recibos de teste. A tabela guarda hashes do token e da conta e o estado do recibo. A propriedade é booleana, independente da campanha. `VERIFIED` aguarda confirmação pelo Google. Apenas `PURCHASED` concede acesso. `CANCELLED` é definitivo para aquele token.
  - 14 testes Node aprovados, incluindo 4 [comerciais](../tests/adb/founder/commercial.test.mjs) com PostgreSQL local (PGlite) e Google simulado. Cobertura de permissões, conta divergente, confirmação com falha e nova tentativa, repetição, reembolso e recompra. No Supabase remoto, RLS ativo, execução das duas RPCs negada a `anon` e `authenticated` e permitida a `service_role`. Consulta de controle sem titularidade e zero recibos após o teste.
  - Em `$env:ORBITAL_ADB_DEVICE`, a prévia do APK temporário retornou `read-only empty`. Em separado, a [sonda Android](../tests/adb/founder/commercial/FounderDisabledProbe.java) chamou o endpoint publicado e recebeu HTTP 403, `SALES_DISABLED`, `owned=false`. O mesmo bloqueio ocorreu no computador ao enviar uma tentativa de habilitação no corpo da requisição. Removidos sonda e APK temporários. Nenhuma transação.
- [x] Integrar a consulta comercial à prévia do jogo principal com vendas bloqueadas.
  - A abertura consulta o inventário local. O botão de login solicita a conta Google e envia o ID token à [função de consulta](../supabase/functions/founder-status/index.ts) publicada no projeto orbital-cloud-sync. A função valida a identidade e consulta a titularidade no banco quando não há token de compra. Com token de compra, verifica o recibo no Google Play e a vinculação à conta.
  - A consulta não grava recibos, confirma pagamentos ou libera benefícios. Os 19 testes Node passaram. O endpoint de consulta rejeitou a chamada sem autenticação com HTTP 401 e o de venda manteve HTTP 403 SALES_DISABLED.
  - Em 28/12, compilação 3.0.3-debug (303) concluída com 16 testes Gradle aprovados (3 de inventário, 8 de nuvem e 5 de funil). Atualização via ADB em `$env:ORBITAL_ADB_DEVICE` sem desinstalar. Em Banco de Dados → Fundador → Entrar com o Google e verificar pacote, a conta 555 retornou `read-only empty` e depois `account check signedEmpty`. A tela mostrou “Conta verificada. Nenhuma compra do pacote encontrada.” Cancelar uma segunda seleção voltou à prévia sem erro e limpou a mensagem. Zero recibos comerciais antes e depois.
- [x] Validar o login Google e a consulta sem compra na versão 3.0.4 (304) do teste interno em 28/12/2026.
  - O ADB em `$env:ORBITAL_ADB_DEVICE` confirmou o pacote principal `com.orbital.peterson` e o instalador `com.android.vending`. Na prévia do Fundador, selecionei a conta 555. O inventário retornou `read-only empty` e a consulta autenticada à função `founder-status` retornou `EMPTY` (log `account check signedEmpty`). A tela mostrou “Conta verificada. Nenhuma compra do pacote encontrada.”
  - Após a consulta, `public.founder_receipts` tinha zero registros. A função comercial `founder` respondeu HTTP 403 com `SALES_DISABLED` e `owned=false`. Nenhuma compra ou alteração no catálogo.
- [x] Em 28/12/2026, validar a titularidade nas funções SQL comerciais com [conta e recibo sintéticos](../tests/adb/founder/commercial/entitlement-rollback.sql). Os 20 testes Node passaram, incluindo o ensaio no PGlite. O mesmo roteiro passou no Supabase orbital-cloud-sync com o papel `service_role`.
  - `VERIFIED` e uma notificação de aprovação isolada mantiveram o acesso bloqueado. `record_founder` com `PURCHASED` concedeu titularidade somente ao dono. `observe_founder` com `CANCELLED` revogou a titularidade. Repetir o cancelamento e reapresentar a aprovação antiga não reativou o recibo.
  - A subtransação desfez as escritas e verificou a ausência dos eventos e do recibo sintéticos. Consulta independente confirmou zero recibos comerciais. No ADB `$env:ORBITAL_ADB_DEVICE`, o Orbital principal 304 da Play Store confirmou `signedEmpty` na conta 555 após a reversão. Sonda independente no Android confirmou HTTP 403 `SALES_DISABLED` e foi removida.
- [x] Testar a [aparência do Fundador](../core/src/orbital/graphics/FounderLivery.java) no Orbital principal em ambiente controlado. O controle “Teste local” existiu apenas na compilação de ensaio do debug. A nave voadora local do núcleo recebe pintura dourada e propulsor azul. O emblema identifica o estado na prévia e no menu.
  - [x] Paridade da pintura no Moto G34 5G por USB em 29/12/2026. O [teste](../tests/adb/founder/commercial/FounderParity.java) carregou o APK principal 3.0.5 (305) em processo separado, com unidade e sessão sintéticas. Em 30 blocos alternados de 20.000 chamadas de `paint`, permaneceram iguais vida atual e máxima, escudo, armadura, hitSize, elevação, posição XY, rotação, velocidade XY, arrasto e multiplicadores de dano, recarga, velocidade e vida. Quatro chamadas ao Batch por pintura ativa e zero sem o benefício, com outro piloto, no chão, morta, fora da origem do núcleo ou após erro do servidor. O emblema aparece no menu e na prévia. O Supabase devolveu 403 `SALES_DISABLED`.
  - Executar na raiz com classes do core compiladas usando [Test-FounderParity.ps1](../tests/adb/founder/commercial/Test-FounderParity.ps1) com `-ArcJar CAMINHO_ARC_CORE -D8 CAMINHO_D8_BAT`. Após seis pares de aquecimento, as medianas de nove blocos por estado foram 8/185 e 7/190 ns por chamada (desligada/ligada) em duas execuções. O Batch apenas conta chamadas. A medição inclui preparação na CPU e exclui rasterização.
  - [x] Comparar a nave local no Glacier em Sandbox no Moto G34 5G via USB (29/12/2026, 720 × 1600). Usamos a instalação separada 3.0.4-debug com controle de ensaio em memória. Na mesma partida, sobre o núcleo e depois sobre a neve, coletamos quatro janelas de aproximadamente 5,6 s por posição, na ordem sem/com/com/sem pintura. O depurador foi desconectado antes de cada coleta. Os [2.685 intervalos](evidencias/p10-glacier/quadros.csv) vêm da apresentação efetiva da SurfaceView no SurfaceFlinger, sem duplicar amostras sobrepostas. FPS calculado por quadros divididos pelo tempo observado.
    - Núcleo sem/com pintura — 59,91/60,00 FPS. Neve — 59,82/59,91 FPS. Agregado — 59,87/59,95 FPS, p99 de 25,10/25,08 ms, máximos de 33,40/25,69 ms. Nenhum intervalo acima de 50 ms ou encerramento inesperado. A pequena variação não demonstra ganho de desempenho.
    - [Comparação ampliada](evidencias/p10-glacier/comparacao.png) com original à esquerda e Fundador à direita, núcleo acima e neve abaixo. O contorno escuro e o centro da nave continuam visíveis. O dourado se mistura aos tons do núcleo e o azul perde contraste sobre as faixas claras da neve. Nas quatro capturas ativas, a área central de 90 × 90 apresentou 95–98 pixels dourados e 82–109 azuis nas cores exatas da pintura. Nas quatro inativas, zero de ambas. Ensaio encerrado com pintura desligada. A função comercial retornou HTTP 403 com `SALES_DISABLED`.
  - [x] Comparar aliados e adversários em combate intenso no Moto G34 5G via USB (29/12/2026, 3.0.4-debug, Glacier em Sandbox). Pelo depurador, adicionamos 18 Flare aliadas e 18 inimigas ao redor da nave local. Em três instantes da simulação (ticks 2637,71, 2680,37 e 2737,35), pausamos e capturamos sem pintura, com pintura e novamente sem pintura. A [comparação em escala original](evidencias/p10-glacier/combate.png) mostra cada instante em uma linha, sem Fundador à esquerda e com Fundador à direita.
    - No recorte de 440 × 460 a partir de (140, 540), as máscaras das cores de equipe `#f25555` e `#ffd37f` mantiveram as mesmas posições nos nove registros, comparados dentro de cada instante. A pintura mudou 118, 176 e 174 pixels respectivamente, em áreas de até 41 × 34 pixels junto à nave local. Ao desligá-la, cada recorte voltou a ser idêntico ao original.
    - Não observamos perda adicional de identificação das equipes com a pintura. Clarões brancos, a mira e a sobreposição das naves dificultaram separar unidades individuais em ambos os estados. O teste compara quadros de combate local e não mede tempo de reação, FPS sob carga ou desempenho em PvP. Encerramos o debug com pintura desligada. A função comercial respondeu HTTP 403 `SALES_DISABLED`.
  - [x] Medir FPS e estabilidade durante combate ativo no Glacier (29/12/2026, Moto G34 5G USB, 3.0.4-debug). Descartamos a primeira série porque a destruição do núcleo abriu a tela de fim de jogo. No novo Sandbox, ajustamos em memória a vida e a vida máxima do núcleo e das 37 unidades para 500.000, nos dois estados. Mantivemos a nave local e 18 Flare por equipe. Ao fim de cada janela, confirmamos o estado da pintura, a nave viva, 37 unidades, 26 a 53 projéteis e partida em andamento.
    - Oito [capturas de controle](evidencias/p10-glacier/combate-fps.png) em ordem de leitura, sem/com/com/sem na primeira linha e com/sem/sem/com na segunda. O depurador saiu antes das medições. Descartamos o primeiro segundo após cada mudança e pausamos apenas fora das janelas. O SurfaceFlinger forneceu [2.681 intervalos de apresentação](evidencias/p10-glacier/combate-fps.csv) em 44,81 s de combate. FPS agregado por tempo total de cada estado.
    - Sem pintura, 1.319 intervalos, 59,75 FPS, p99 de 25,29 ms e máximo de 33,33 ms. Com pintura, 1.362 intervalos, 59,91 FPS, p99 de 25,12 ms e máximo de 25,60 ms. Nenhum intervalo acima de 50 ms ou encerramento inesperado. O Android indicou estado térmico 0 no início e no fim.
    - Não observamos perda relevante com a pintura. O combate evoluiu entre janelas e a diferença de 0,16 FPS não demonstra ganho. O teste curto não cobre PvP, aquecimento prolongado ou a versão de distribuição. Encerramos o debug com pintura desligada e confirmamos HTTP 403 `SALES_DISABLED` no backend comercial.
  - [x] Conferir a pintura no JxJ local do Glacier em 29/12/2026 (Moto G34 5G via USB, 3.0.5-debug). Com `rules.pvp=true` e o jogo pausado no tick 318,09, o depurador criou três Alpha e vinculou a central ao jogador. Alternamos a aparência em memória e invertemos as equipes das naves e do jogador. Na [comparação](evidencias/p10-glacier/pvp.png), cada trio mostra aliado, jogador e adversário. À esquerda sem pintura, à direita com pintura. Equipe local vermelha acima e amarela abaixo.
    - Nas duas equipes, só 135 pixels do jogador mudaram no recorte de 400 × 100. As máscaras de vermelho e amarelo permaneceram idênticas, inclusive no propulsor. Ao remover a pintura, os recortes voltaram ao original. Vida 150, armadura e escudo 0, hitSize 8 e multiplicadores de dano, recarga e velocidade 1 em ambos os estados.
    - Em cada equipe, os hashes SHA-256 de `writeSync` do jogador (46 bytes) e da nave (105 bytes) coincidiram com e sem pintura. A inversão das equipes alterou ambos os hashes. Nenhuma vantagem detectada nos atributos e marcadores verificados. O ensaio terminou com a pintura desligada e o debug fechado. A função comercial respondeu 403 `SALES_DISABLED`.
  - [x] Validar a perspectiva adversária com dois clientes conectados no Glacier em 29/12/2026. O Moto G34 5G (3.0.5-debug, ADB USB) hospedou o JxJ na equipe vermelha. O desktop entrou na amarela via ArcNet na rede local e observou pela câmera livre, sem pilotar uma nave. A partida avançou durante as medições. Alternamos somente a aparência em memória no debug, sem recibo. O backend comercial respondeu HTTP 403 com `SALES_DISABLED`.
    - [Capturas de 120 × 120](evidencias/p10-glacier/pvp-rede.png) do Moto acima e da câmera adversária abaixo, da esquerda para a direita antes, durante e após a ativação. No Moto, o dourado e o azul passaram de 0/0 para 97/96 pixels e voltaram a 0/0. A contagem local de vermelho variou entre 335, 300 e 322. No desktop, as duas cores da pintura ficaram em zero e os mesmos 115 pixels de vermelho permaneceram nas três capturas. A pintura foi visível apenas ao piloto.
    - Com a pintura ativa, o deslocamento da nave 342 de (658,1356 1713,426) para (688,0738 1692,4188) chegou ao cliente adversário com as mesmas coordenadas e 220 de vida. A aparência foi desligada e os dois aplicativos foram encerrados. Teste em LAN, sem sessão EOS.
  - [ ] Comparar dano e velocidade em duelo com dois pilotos ativos, com e sem pintura. A posição sincronizada não comprova igualdade de velocidade nem de dano.
  - Moto G34 5G por USB, pacote separado `com.orbital.peterson.debug`, 3.0.4-debug. O botão ativou e removeu os visuais e o reinício limpou a ativação. Em Sandbox no Glacier, o depurador abriu a lista de mapas personalizados e depois desativou a aparência durante a partida. Na área de 88 × 88 da nave, a pintura e o propulsor passaram de 102 e 96 pixels das cores exatas para zero. A unidade permaneceu viva, com elevação 1 e hitSize 11. Ancient Caldera falhou na leitura da região map antes da partida (índice 65536 fora do limite).
  - Ajuste final em retrato no Moto (720 × 1600). O emblema passa para baixo do logotipo quando falta espaço lateral. A [comparação de capturas](../tests/adb/founder/commercial/Test-Livery.ps1) na região (290, 310, 145, 68) mediu 0/0 pixels dourados e azuis antes, 730/225 ao ativar e 0/0 ao remover. Compilação aprovada e 18 testes Gradle passaram (2 de aparência, 3 de inventário e 13 de campanha). O servidor manteve HTTP 403 SALES_DISABLED.
- [x] Em 29/12/2026, integrar os visuais à [titularidade autenticada](../supabase/functions/founder-status/handler.mjs). O botão de ativação manual foi removido. O jogador inicia a verificação Google. Apenas a resposta ENTITLED para founder_pack com owned=true e salesEnabled=false e com token de compra presente ativa o conjunto.
  - Publicadas no orbital-cloud-sync a [consulta SQL por conta e recibo](../supabase/migrations/20261229000000_founder_receipt_active.sql) e a Edge Function founder-status. A função exige compra comercial confirmada pelo Play e o mesmo recibo PURCHASED para o dono no banco. Uma compra de teste, outro recibo da conta ou o save não bastam. RPC negada a anon e authenticated, permitida a service_role. Controle negativo aprovado. Consulta sem login HTTP 401, venda HTTP 403 SALES_DISABLED e zero recibos comerciais.
  - [Revalidação](../android/src/orbital/android/FounderRefresh.java) a cada 60 segundos após ativação, mesmo com a prévia fechada. Troca de conta, falha ou negativa desativam os visuais. A [sessão](../core/src/orbital/service/FounderAppearance.java) expira após 120 segundos sem renovação e não é gravada. Reinício ou expiração do login exige nova verificação Google.
  - 21 testes Node e 21 testes Gradle aprovados (5 de aparência, 3 de inventário e 13 de campanha). O ensaio com PGlite e Play simulado gerou respostas de concessão e revogação que passaram pelo decodificador Android na JVM. Nenhuma venda, alteração no catálogo ou criação de recibos comerciais.
  - APK 3.0.4-debug (304) gerado sem instalar. A primeira compilação de testes encontrou símbolos ausentes em MobaMatchTest.java. Apenas esse arquivo foi excluído da compilação de testes por um script Gradle temporário. A suíte completa do MOBA não foi validada.
- [x] Em 29/12/2026, Moto G34 5G por USB, Orbital principal `com.orbital.peterson` 3.0.5 (305), instalado por `com.android.vending`. A prévia gratuita não exibia ativação manual nem compra. A consulta local retornou `read-only empty`. Após selecionar a conta 555, o log do aplicativo registrou `account check signedEmpty`. A tela exibiu “Conta verificada. Nenhuma compra do pacote encontrada.” A mensagem permaneceu ao fechar e reabrir a prévia.
  - Na área do emblema abaixo do logotipo (290, 310, 145, 68), as capturas do menu antes e após a consulta mostraram zero pixels dourados e azuis. Os 730/225 pixels da referência positiva pertencem ao ensaio anterior no debug. No Supabase, zero recibos e zero compras ativas. O endpoint comercial respondeu HTTP 403 SALES_DISABLED. Nenhuma compra, edição de recibo ou mudança no catálogo.
- [ ] Na versão distribuída, validar a ativação da pintura, do propulsor e do emblema com recibo elegível e a remoção após revogação com a prévia fechada. Manter as vendas desativadas.
  - Nova tentativa em 29/12/2026 às 02h55 no Moto G34 5G por USB, pacote principal 305 da Play Store. Com a conta 555, o Play retornou `read-only empty` e o Supabase retornou `signedEmpty`. A consulta independente encontrou 0 recibos, 0 ativos. O endpoint de venda manteve HTTP 403 `SALES_DISABLED`. Não houve concessão nem revogação.
  - A [consulta](../supabase/functions/founder-status/handler.mjs) exige o recibo do mesmo comprador e produto, confirmado pelo Play e ativo no banco. A [verificação comercial](../supabase/functions/founder/receipt.mjs) rejeita compras de teste. Inserir uma linha manualmente não satisfaz essas condições. A revalidação a cada 60 segundos só começa depois de `ENTITLED`.
- [ ] Validar o ciclo completo Google Play → Pub/Sub → Supabase → benefícios em ambiente isolado. A consulta publicada não cria titularidade e o endpoint de vendas continua bloqueado.

- [x] Em 28/12/2026, configurar e validar o trecho Pub/Sub → Supabase comercial. O Google Play recebeu acesso de publicação no tópico `projects/orbital-play-games/topics/orbital-founder-commercial`. A assinatura `orbital-founder-commercial-push` usa OIDC, espera de 10 a 600 segundos entre tentativas e limite configurado de 5 entregas antes da fila `orbital-founder-commercial-dlq`, com assinatura `orbital-founder-commercial-review`.
  - A [função founder-events](../supabase/functions/founder-events/receive.mjs) consulta o Google Play para conferir recibos. A [migração comercial de eventos](../supabase/migrations/20261228010000_founder_events.sql) foi aplicada diretamente em orbital-cloud-sync. Registra ID e tipo sem token bruto. Somente cancelamento confirmado pode revogar recibo existente. Nenhuma aprovação concede benefícios ou confirma pagamento nesta etapa.
  - A mensagem direta `id-omitido` foi registrada como TEST. A primeira mensagem via CLI perdeu as aspas do JSON e foi encaminhada à fila de falhas. Conferimos o conteúdo e confirmamos o recebimento apenas dessa mensagem inválida. A chamada sem autenticação recebeu 401. Os 17 testes locais passaram. A sonda ADB em `$env:ORBITAL_ADB_DEVICE` confirmou 403 SALES_DISABLED, owned=false. Zero recibos comerciais. Somente debug e foundertest instalados.
- [x] Após o responsável salvar as notificações de produtos únicos e enviar o teste pelo Play Console do Orbital principal, o Supabase registrou o segundo TEST em founder_events, ID id-omitido, às 21h15min40s de 28/12/2026 (UTC−3). Aprovação e reembolso comerciais reais permanecem sem teste.

- [x] Confirmar em 28/12/2026 às 17h30 que o Google Play reconhece o produto do Orbital principal e que as vendas permanecem bloqueadas.
  - A função temporária restrita no Supabase consultou o catálogo e o produto `com.orbital.peterson` / `founder_pack` com HTTP 200. A única opção, `founder-standard` do tipo Comprar, retornou [INACTIVE](https://developers.google.com/android-publisher/api-ref/rest/v3/monetization.onetimeproducts). As 174 regiões configuradas como disponíveis não ativam a opção. A resposta confirma indisponibilidade atual, sem estabelecer o histórico de ativação.
  - A leitura de compras anuladas passou a HTTP 200. ProductPurchaseV2 rejeitou o token fictício com HTTP 400 `Invalid Value`. Não houve validação de recibo comercial real. A função de diagnóstico foi removida.
  - Os 15 testes locais passaram. Em `$env:ORBITAL_ADB_DEVICE`, a sonda ADB recebeu HTTP 403 `SALES_DISABLED` e `owned=false` da função `founder` e foi removida. Banco comercial com zero recibos. Na ocasião, apenas os pacotes de depuração e de teste estavam instalados. A conferência pela Play Store ocorreu posteriormente na 3.0.4.

- [x] Integrar a prévia ao menu do jogo principal com vendas desativadas (28/12/2026). O [adaptador Android](../android/src/orbital/android/AndroidFounderInventory.java) consulta o Google Play apenas ao tocar em **Consultar pacote no Google Play**. O [inventário](../core/src/orbital/service/FounderInventory.java) exige o pacote do próprio aplicativo e usa o ID cadastrado `founder_pack`. Ignora `founder_test` e compras de outros aplicativos. Um resultado local de compra fica sem validação e não concede benefícios. A consulta não altera saves nem envia recibos ao Supabase de testes.
  - O Gradle compilou o APK de depuração e os 16 testes passaram sem casos ignorados. Foram 3 de [inventário](../tests/src/test/java/FounderInventoryTest.java), 8 de campanha na nuvem e 5 de métricas. A inspeção do APK assinado encontrou a consulta e nenhuma chamada para abrir pagamento, confirmar ou consumir compras.
  - No ADB `$env:ORBITAL_ADB_DEVICE`, o APK temporário `com.orbital.peterson.foundercheck` exibiu o menu de computador. Abrimos **Banco de Dados → Fundador · Prévia gratuita**, consultamos, voltamos e reabrimos por **Banco de Dados → Sobre**. A mensagem anterior desapareceu. As duas consultas retornaram `read-only empty` e a tela informou que não havia compra nesse aplicativo. Nenhum pagamento foi iniciado. Removemos apenas o APK temporário.
  - [x] Em 29/12/2026, [roteiro](../tests/adb/founder/README.md) no Moto G34 5G por ADB USB, Orbital principal 3.0.5 (305) instalado pela Play Store. A estrela do menu e **Sobre → Fundador · Prévia gratuita** abriram a mesma tela. A consulta local pela estrela retornou `read-only empty`. Ao reabrir por Sobre, a mensagem anterior tinha desaparecido. A segunda consulta deu o mesmo resultado.
  - [x] Na prévia aberta por Sobre, o botão Voltar do Android fechou o seletor Google sem selecionar conta. O log registrou `account check null`. A prévia voltou ao estado inicial, sem erro nem aviso de compra cancelada. Uma terceira consulta ao Play funcionou sem reiniciar. As capturas de 720 × 1600 foram idênticas entre as duas entradas e após o cancelamento, e os resultados das três consultas também coincidiram (comparação por SHA-256).
  - O Supabase manteve HTTP 403 `SALES_DISABLED` e zero recibos comerciais. Nenhuma compra ou mudança no catálogo. Métricas locais continuaram desligadas. O ensaio não mede interesse espontâneo nem comprova a concessão ou a revogação de benefícios.

- [x] Separar o teste de interesse da venda. A [prévia gratuita](../core/src/orbital/ui/dialogs/FounderDialog.java) em Sobre apresenta um conceito de nave, propulsor e emblema. O botão de interesse depende da opção de métricas da campanha. Os eventos locais `founderPreview` e `founderInterest` contam uma primeira ocorrência por coorte. Não representam conversão paga. O preço proposto, a estação, o título e a moldura da oferta final continuam em avaliação.
- [x] Testar o [registro separado de recibos](../supabase/migrations/20261218000000_founder_test.sql) em PostgreSQL local com PGlite 0.6.3 e [respostas simuladas](../tests/adb/founder/receipts.test.mjs). O [verificador](../supabase/functions/_shared/founder.mjs) consulta [ProductPurchaseV2](https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2/getproductpurchasev2), exige compra de teste, produto e conta correspondentes, registra o hash do token e só então solicita [confirmação](https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.products/acknowledge). Repetições usam a mesma linha. Cancelamento é definitivo para aquele token. A propriedade de teste é booleana e independente do save.
- [x] Validar o diálogo no APK isolado em x86_64 com métricas desligadas e ligadas. Após o primeiro toque, o agradecimento permanece ao reabrir na mesma coorte. Para repetir, executar [Build-Founder.ps1](../tests/adb/founder/Build-Founder.ps1) com as dependências da P9 e [Run-Founder.ps1](../tests/adb/founder/Run-Founder.ps1) com `-Serial ENDEREÇO -Adb CAMINHO_DO_ADB` no PowerShell 7.4 ou superior, em 1600 × 900 com escala padrão. O teste abre diretamente o diálogo e grava capturas em `android/build/preview-p10-auth`.
- [x] Validar o interesse no Orbital principal 3.0.5 (305) pelo ADB USB no Moto G34 5G em 29/12/2026. Pela estrela do menu, com métricas desligadas, a prévia orientou como ativá-las, sem botão de interesse e sem criar `local-funnel.properties`. Com métricas ligadas em Configurações → Jogo, abrir a prévia gravou somente `existing.founderPreview=1798524027640` entre os eventos do Fundador. Tocar em “Tenho interesse” acrescentou `existing.founderInterest=1798524039390`. Excluir esses dois eventos de QA da análise de demanda espontânea.
  - Repetir o toque, reabrir e reiniciar o jogo (PID 5932 → 8127) manteve “Obrigado pela opinião” desabilitado e o arquivo idêntico. Após restaurar as métricas desligadas e reiniciar (PID 10260), a orientação reapareceu e o SHA-256 do relatório continuou igual. O histórico local foi preservado.
  - A função comercial `founder` respondeu HTTP 403 com `SALES_DISABLED` e `owned=false`. A consulta de leitura em `founder_receipts` retornou zero recibos. Nenhuma compra iniciada.
- [ ] Validar interesse com jogadores e concluir os critérios P0. Para o pacote permanente, usar produto único sem assinatura. Manter a venda desativada.
- [x] Incluir [Billing 9.2.1](https://developer.android.com/google/play/billing/release-notes) nos pacotes isolados com `-PfounderProbe`. O [cliente Android](../tests/adb/founder/billing/FounderBilling.java) consulta compras ao abrir, retomar ou restaurar. O catálogo fornece preço e oferta. A compra exige ação manual e sessão autorizada. O aplicativo não concede benefícios nem consome o produto.
- [x] Preparar a [função de teste](../supabase/functions/founder-test/index.ts) com autenticação por ID token do Google, lista de contas de teste permitidas e credenciais do Android Publisher exclusivas do servidor. A conta vinculada ao pedido deriva do identificador autenticado. O pacote fixo é `com.orbital.peterson.foundertest` e o produto único de teste adotado é `founder_test`. A consulta de propriedade local do servidor impede uma segunda compra quando existe concessão sem recibo disponível para revalidação.
- [x] Confirmar pacote, cadastrar produto, configurar [testadores de licença](https://developer.android.com/google/play/billing/test) e cadastrar credenciais.
- [x] Confirmar a compra licenciada e a restauração da versão 202 no mesmo aparelho.
- [x] Validar reenvio de notificações em ambiente remoto. As duas entregas de 27/12 retornaram HTTP 204 e preservaram os recibos cancelados.
- [x] Implementar [notificações de teste](../supabase/functions/founder-notifications/handler.mjs) para compra, cancelamento e reembolso. O servidor consulta o Android Publisher novamente e solicita reentrega pelo Pub/Sub quando a confirmação falha ou o cancelamento ainda não aparece. Cinco testes locais em Node passaram, incluindo simulações de mensagens duplicadas, atrasadas e de origem não autorizada com banco PGlite.
- [x] Validar o push autenticado com compra licenciada e reembolso de teste na versão 204.
- [x] Conferir a política de novas tentativas e validar a entrega à fila de mensagens não processadas no ambiente remoto. Em 28/12/2026 o Pub/Sub encaminhou a mensagem de teste após 10 tentativas.
- [x] Validar o ciclo de compra licenciada e recuperação em dois aparelhos com o mesmo recibo.

- [x] Consultar o inventário pelo SDK no ADB e verificar o bloqueio da compra quando o catálogo falha. A consulta retornou `inventory=0` (código de sucesso, não uma quantidade de compras). A captura `android/build/preview-p10/billing.png` mostra o botão desativado.
- [x] Repetir em 19/12/2026 no ADB autorizado `$env:ORBITAL_ADB_DEVICE`. No Android 9 o executor passou a transferir o APK antes de instalar. O Google Play respondeu `inventory=0` e `catalog=0 found=0`, com [PRODUCT_NOT_FOUND (3)](https://developer.android.com/reference/com/android/billingclient/api/UnfetchedProduct.StatusCode) para `founder_test`. Conferir cadastro e disponibilidade do produto para o pacote `com.orbital.peterson.foundertest` e para a conta licenciada. O pacote do aplicativo principal é diferente.
- [x] Em 21/12/2026 o APK de depuração no Android 9 x86_64, ADB `$env:ORBITAL_ADB_DEVICE`, retornou `inventory=0` e `catalog=0 found=1`. A tela exibiu R$ 9,99, entrada com Google e compra bloqueada sem sessão. O erro de produto indisponível observado em 19/12 não se repetiu.

A primeira compilação pode usar `Build-Founder.ps1 -Online` para baixar as dependências. O executor automatizado não envia credenciais reais nem inicia checkout. Para um ensaio autorizado com conta licenciada, consultar o [roteiro de teste](../tests/adb/founder/README.md).

#### Supabase e Android · teste interno de 21/12/2026

- [x] Confirmar pelas capturas do projeto orbital-testes a tabela com RLS, as duas funções SQL e a execução restrita a service_role entre os três papéis consultados. Manter as permissões personalizadas. O painel de exposição padrão substituiria essas permissões.
- [x] Publicar founder-test e cadastrar os três segredos no ambiente de teste conforme capturas e relato do administrador. O POST sem credencial retornou 401. Após cadastrar o certificado usado no Android 9 e incluir a conta de teste na lista do servidor, o login da versão 202 retornou `READY`.
- [x] Integrar o [login Google](../tests/adb/founder/billing/FounderLogin.java) ao cliente de teste. O ID token fica em memória até fechar o diálogo ou receber rejeição. O aplicativo envia o recibo por HTTPS após a compra ou restauração. A validação ocorre no servidor. Nenhum benefício na campanha.
- [x] Gerar e verificar `deploy/android/Orbital-Fundador-Testes-202.aab`, versão 2.0.2-fundador (202), ARM64 e x86_64. O certificado de envio coincide com o da versão 201. Arquivo SHA-256 ao lado do pacote. A versão anterior foi preservada.
- [x] Executar os cinco testes de servidor com Node e PGlite, todos aprovados. O Google Play foi simulado nesses testes. Na suíte geral, 112 de 113 passaram. EvolutionBatchTest.drillBonusMatchesActualRestorationAndRespectsCap esperava 101 e recebeu 200 na linha 176. A geração de minério em rechargeNearby substitui o valor retornado pela reserva da raridade. A mecânica da perfuratriz ficou fora desta alteração.
- [x] Validar no ADB com `Run-Founder.ps1 -Serial $env:ORBITAL_ADB_DEVICE -CheckServer`. A prévia e sua persistência passaram. Às 15h03 o APK de depuração chamou o Supabase com uma credencial inválida fixa e registrou `VERIFY` seguido de `AUTH_401`, sem abrir compra. O executor removeu o APK isolado. O AAB assinado não inclui essa entrada de depuração. A segunda execução da suíte geral reproduziu a mesma falha da perfuratriz.
- [x] Na versão 202, testar rejeição da conta ausente da lista (403), autorização após cadastro e compra com cartão de teste aprovado. O administrador confirmou um único registro PURCHASED na tabela. Restaurar e reiniciar com a mesma conta resultaram em VERIFIED. A tela manteve a compra bloqueada.
- [x] Repetir a restauração da compra no Moto G34 5G com a mesma conta Google.

#### Versão 203 · retorno do Google Play

- [x] Corrigir em [FounderBilling](../tests/adb/founder/billing/FounderBilling.java) e [FounderReconciliation](../tests/adb/founder/billing/FounderReconciliation.java) a sequência observada na 202. Depois de VERIFY, o retorno USER_CANCELED invalidava a resposta do servidor. Agora, se o inventário já trouxe o recibo, o aplicativo preserva a validação. Se o retorno chega primeiro, consulta novamente o inventário. Sem recibo e com resposta negativa do servidor, informa que nenhuma compra foi confirmada. Falhas de rede ou autenticação mantêm a compra bloqueada.
- [x] Rodar oito verificações da lógica de retorno na JVM e no Android 9 x86_64 pelo ADB `$env:ORBITAL_ADB_DEVICE`. Os cinco testes de servidor passaram com PGlite e Google Play simulado. A versão 202 da Play Store foi preservada. Nova restauração no aparelho retornou QUERY → VERIFY → VERIFIED, com Testar compra desativado. Nenhuma nova compra ou solicitação de reembolso.
- [x] Gerar e assinar `deploy/android/Orbital-Fundador-Testes-203.aab` (2.0.3-fundador, código 203, ARM64 e x86_64). Conferidos manifesto, mesmo certificado de envio da 202, assinatura, integridade do arquivo e soma SHA-256. A publicação fica a cargo do administrador.
- [x] Confirmar a versão 203 instalada pela Play Store no Android 9 via ADB `$env:ORBITAL_ADB_DEVICE`. O recibo foi reconhecido após login e restaurado manualmente. Em nova execução, a sessão antiga recebeu 401, o login renovado retornou VERIFIED e a restauração seguinte também. Testar compra permaneceu desativado.
- Repetição com outra conta licenciada dispensada em 28/12. A versão 204 foi testada com a conta já usada nas compras anteriores.

#### Versão 204 · saída sem pagamento e restauração · 27/12/2026

- [x] No ADB `$env:ORBITAL_ADB_DEVICE`, abrir o pagamento do Pacote Fundador e voltar com o cartão de teste exibido, sem confirmar. O jogo consultou o inventário, validou no servidor e voltou a READY com “Nenhuma compra confirmada”. Restaurar repetiu a consulta e voltou a READY. Antes e depois, o Supabase mostrou dois recibos CANCELLED e propriedade falsa.
- [x] Corrigir em [FounderReconciliation](../tests/adb/founder/billing/FounderReconciliation.java) a repetição do aviso na restauração seguinte. O aviso passa a aparecer uma vez após a saída sem pagamento. Passaram 21 verificações na JVM e as mesmas 21 no Android via DEX, além do temporizador Android (30.031 ms) e dos sete testes locais de servidor.
- A limpeza do aviso após Restaurar tem cobertura automatizada. A confirmação visual na 206 ficou inconclusiva e o teste com perfil separado foi dispensado.
- [x] Na versão interna 207, cancelar **Trocar conta Google** com Voltar e conferir que a conta compradora volta a `VERIFIED` sem novo login manual.

#### Versão 204 · cartão recusado e aprovação lenta · 27/12/2026

- [x] Validar a recusa imediata no ADB `$env:ORBITAL_ADB_DEVICE`. O Google Play exibiu a recusa do cartão de teste. Ao fechar o aviso, o jogo registrou FLOW=3, consultou o inventário e voltou a READY. Antes e depois da tentativa, o Supabase mostrou somente dois recibos CANCELLED e propriedade falsa.
- [x] Iniciar um pedido com o cartão de teste lento de aprovação. O jogo registrou PENDING, exibiu “Compra em espera. Nenhum benefício liberado.” e desativou **Testar compra**. Durante a espera, o Supabase manteve os dois recibos cancelados, sem criar um novo registro nem conceder o pacote.

- [x] Confirmar a aprovação automática sem tocar em Restaurar. O ADB registrou PENDING às 12h49min38s, VERIFY às 12h50min39s e VERIFIED às 12h50min42s (cerca de 65 segundos após o primeiro PENDING). A janela confirmou o pacote e manteve Testar compra desativado. Após AUTO_REFRESH, o jogo voltou a VERIFIED às 12h51min15s. A função `founder-test` respondeu HTTP 200 nas duas validações. As duas consultas ao banco mostraram um PURCHASED, dois CANCELLED e propriedade verdadeira. A compra de teste permanece ativa.
- [x] Verificar separadamente a notificação de aprovação de produto único pelo Pub/Sub. O ensaio de 27/12 mostrou apenas as chamadas do aplicativo. A versão 207 confirmou a aprovação com o jogo fechado em 28/12.

#### Versão 204 · recuperação após reinstalação · 27/12/2026

- [x] Desinstalar apenas `com.orbital.peterson.foundertest` pelo ADB `$env:ORBITAL_ADB_DEVICE` e confirmar a remoção do pacote e do arquivo de configurações. Reinstalar pela Play Store sem repor arquivos locais. O Android registrou nova instalação às 12h54min36s, versão 204, instalador `com.android.vending`.
- [x] Confirmar NO_SESSION na primeira abertura. Após o login com a mesma conta, o jogo passou automaticamente a VERIFIED às 12h55min23s e desativou **Testar compra**. Ao tocar em **Restaurar**, a nova consulta voltou a VERIFIED às 12h55min42s.
- [x] Comparar os recibos do Supabase antes da desinstalação e após a restauração. Os mesmos três recibos mantiveram os vínculos com o jogador e os estados anteriores (um PURCHASED e dois CANCELLED). A propriedade permaneceu ativa, sem duplicação nem nova compra. O teste cobre a titularidade no mesmo aparelho. A versão de teste não concede benefícios de campanha.

#### Versão 207 · aprovação pelo Google Play com o jogo fechado · 28/12/2026

- No Play Console do app de teste, o administrador informou que ativou e salvou a opção que inclui [todos os produtos únicos nas notificações](https://developer.android.com/google/play/billing/getting-ready). Após o reembolso com remoção da titularidade do pedido anterior, o Supabase registrou dois eventos `CANCELLATION_RECORDED` às 11h59min12s de Brasília. Ambos retornaram HTTP 204. O banco ficou com três recibos cancelados e nenhum ativo.
- No Moto G34 5G, a conta 555 chegou a `READY`. O Google Play apresentou um erro ao selecionar a forma de pagamento na primeira tentativa (`FLOW=6`, antes de confirmar). Reabrimos o pagamento e confirmamos um único pedido do Pacote Fundador com o cartão de teste lento de aprovação, identificado pelo Google Play como pedido sem cobrança.
- Encerramos o jogo via ADB antes da aprovação. Às 12h02min21s o banco ainda tinha apenas três recibos cancelados. Às 12h02min37s (15:02:37 UTC), `founder-notifications` registrou `PURCHASE_CONFIRMED` e respondeu HTTP 204. Às 12h02min52s, antes de reabrir o jogo, havia exatamente um recibo `PURCHASED` e três `CANCELLED`. Não houve chamada a `founder-test` entre o pedido e a aprovação.
- Ao reabrir o jogo e selecionar a 555, o ADB registrou `VERIFIED` às 12h03min30s. O painel exibiu o pacote confirmado e manteve **Testar compra** desativado sem tocar em **Restaurar**. A compra de teste permanece ativa.
- O Cloud Monitoring registrou uma entrega `ack_204` na assinatura `orbital-founder-test-push` no intervalo encerrado às 15:03 UTC e zero mensagens pendentes nas duas assinaturas. Às 12h04min03s de Brasília, o jogo voltou a `VERIFIED` após `AUTO_REFRESH`. As duas consultas do jogo retornaram HTTP 200 e o banco manteve um recibo ativo e três cancelados, sem duplicação.
- Passaram os dez testes Node com PGlite. O teste de reentrega agora verifica que uma falha na confirmação ao Google Play não emite `PURCHASE_CONFIRMED`, que o sucesso registra uma única compra e que uma aprovação atrasada após o cancelamento gera `INACTIVE`.

#### Reentrega e fila de falhas do Pub/Sub · 28/12/2026

- Conferimos no projeto `orbital-play-games` a assinatura `orbital-founder-test-push`, o destino autenticado `founder-notifications`, a audiência, o prazo de 60 s para confirmação e a política de novas tentativas com intervalos configurados de 10 a 600 s. O limite configurado é de 10 tentativas. Conferimos também os vínculos do agente do Pub/Sub para receber na origem e publicar na fila de falhas.
- Publicamos uma única mensagem sintética sem token de compra no tópico `orbital-founder-test`. ID do Pub/Sub `id-omitido` e UUID de correlação `uuid-omitido`. O Cloud Monitoring registrou HTTP 400, resposta esperada para a combinação inválida de tipos de evento.
- O Pub/Sub registrou a publicação às 14:40:41.013 UTC e o encaminhamento ao tópico `orbital-founder-test-dlq` às 14:47:37.231 UTC, após 6 min 56,218 s. A mensagem recebida em `orbital-founder-test-review` identificou a assinatura de origem e trouxe `CloudPubSubDeadLetterSourceDeliveryCount=10`. O observador confirmou somente a mensagem correspondente ao teste.
- O Cloud Monitoring registrou dez respostas HTTP 400, um encaminhamento bem-sucedido à fila de falhas e um ACK na assinatura de revisão. Às 14h50 UTC, `num_undelivered_messages` indicava zero nas assinaturas de origem e de revisão.
- Passaram 11 testes Python e 10 testes Node, incluindo a rejeição da mensagem por dez vezes sem chamar o Android Publisher ou o banco no teste local. O ensaio de falha não exigiu compra, reembolso, mudança de permissões ou alteração das assinaturas.
- [Procedimento para repetir o teste](../tests/adb/founder/README.md#reentregas-e-fila-de-falhas-do-pacote-fundador) e [atributos de encaminhamento do Pub/Sub](https://docs.cloud.google.com/pubsub/docs/dead-letter-topics).

#### Cancelamento da troca de conta no Moto G34 5G · 28/12/2026

- Versão 207 preparada para envio ao teste interno em `deploy/android/Orbital-Fundador-Testes-207.aab`. O bundletool validou o pacote `com.orbital.peterson.foundertest`, versão `2.0.7-fundador`, com ARM64 e x86_64. Assinatura conferida com o mesmo certificado de envio da 206. SHA-256 do AAB `A131ABB8FE89415892B04667824EE62F2537BF9A5B0DD2B8C45E3777E422C1FB`.

- Na versão 206 instalada pela Play Store, a conta 555 chegou a `VERIFIED` às 10h54min28s. Ao fechar o seletor com Voltar sem escolher outra conta, o jogo passou por `LOGIN_FAILED` e `NO_SESSION` às 10h54min53s. O novo login manual recuperou o pacote às 10h55min19s no mesmo processo. Nenhuma compra foi iniciada.
- Correção no código de teste. Ao cancelar uma troca, o jogo usa o token anterior em memória para consultar novamente o inventário e validar a propriedade no servidor. Cancelar o primeiro login mantém o jogador sem sessão. Falhas e seleções de outra conta não reutilizam o token anterior.
- Passaram 70 verificações do `Test-Reconciliation.ps1`, incluindo os dois novos casos na JVM e via DEX no Moto.
- **Versão 207 aprovada no Moto G34 5G.** O ADB confirmou a instalação pela Play Store e o mesmo processo (PID 25999) durante todo o teste. Na abertura, selecionamos a conta 555 e o pacote chegou a `VERIFIED` às 11h31min44s. Tocamos em **Trocar conta Google** e pressionamos **Voltar** sem escolher outra conta.
- Às 11h32min05s, o jogo iniciou `QUERY → inventory=0 → VERIFY → VERIFIED`. A consulta levou 2,24 s. O painel voltou a exibir “Pacote de teste confirmado. Sem efeitos na campanha.” com **Testar compra** desativado. Não houve novo login manual, toque em **Restaurar** nem abertura do pagamento.
- A revalidação automática começou às 11h32min37s (`AUTO_REFRESH`) e confirmou o pacote novamente às 11h32min40s.

#### Versão 206 · saída sem pagamento no Moto G34 5G · 27 e 28/12/2026

- Selecionamos a conta 98 na Play Store e autorizamos novamente o login dela no Orbital Testes. A conta 555 tinha o pacote ativo. O jogo exibiu “Esta compra está vinculada a outra conta Google” com Testar compra desativado.
- Fizemos backup dos quatro APKs e dos 18 arquivos externos acessíveis. Reinstalamos a versão 206 pela Play Store com preservação de dados. Os 18 arquivos mantiveram os mesmos hashes.
- Em 28/12 às 10h47, com a 98, o ADB registrou `QUERY → inventory=0 → VERIFY → ACCOUNT_MISMATCH`. O zero é o código de sucesso da consulta. O painel voltou a bloquear a compra. A tela de pagamento não abriu e nenhuma compra foi realizada.
- As 66 verificações de `Test-Reconciliation.ps1` passaram, inclusive a limpeza do aviso na JVM e no Android. Encerramos o cenário sem criar outro perfil.

#### Versão 206 · abertura offline com uma conta autorizada · 27/12/2026

- No Moto G34 5G, encerramos o jogo e desligamos o Wi-Fi via ADB USB. O Android confirmou ausência de rede antes e depois da abertura. O painel exibiu “Aguardando conexão para recuperar o login Google…” com **Testar compra** desativado. O processo 27039 registrou `SESSION_WAIT` às 22h53min29s.
- Religamos o Wi-Fi às 22h53min41s, mantendo os dados móveis como estavam. O jogo iniciou `SESSION_RECOVER` às 22h53min47s e confirmou o pacote com `VERIFIED` às 22h53min52s. Não houve toque no painel, escolha manual de conta, nova abertura ou compra.
- Após 30 segundos, o mesmo processo registrou `AUTO_REFRESH` às 22h54min22s e voltou a confirmar o pacote às 22h54min25s.

#### Versão 206 · segundo plano e fechamento do painel no Moto G34 5G · 27/12/2026

- No processo 29124, abrimos o jogo sem internet e voltamos à tela inicial do Android. Religamos o Wi-Fi às 22h56min12s. Às 22h56min27s havia rede ativa e apenas `SESSION_WAIT` no registro. Ao trazer o jogo de volta ao primeiro plano, o ADB registrou `SESSION_RECOVER` às 22h56min29s e `VERIFIED` às 22h56min36s, sem seleção manual.
- No processo 31273, tocamos em **Fechar** durante `SESSION_WAIT`, ainda sem rede. Religamos o Wi-Fi às 22h57min12s. O menu permaneceu visível sem reabrir o painel ou pedir login até 22h57min54s.
- Na abertura seguinte com internet, o processo 32621 recuperou a sessão e confirmou o pacote às 22h58min17s. Os sete casos de `FounderSessionTest` passaram na JVM. O Wi-Fi ficou ligado e os dados móveis mantiveram a configuração anterior. Não houve compra ou reembolso.

#### Versão 206 · login automático com uma conta autorizada · 27/12/2026

- Na conta alternativa, desativamos **Fazer login com o Google** somente para `com.orbital.peterson.foundertest`. Após atualizar a lista de apps vinculados, a busca por Orbital não encontrou o vínculo. A conta permaneceu no Moto G34 5G e a compradora continuou autorizada.
- Encerramos e reabrimos o jogo duas vezes pelo ADB USB, sem limpar os dados. No processo 25206, `SESSION_RECOVER` às 22h51min09s levou a `VERIFIED` às 22h51min15s. No processo 25988, a recuperação começou às 22h51min36s e o pacote foi confirmado às 22h51min41s.
- Nas duas aberturas, o painel confirmou a compra existente sem seleção manual, login por botão ou toque em **Restaurar**. **Testar compra** permaneceu desativado. Nenhuma nova compra foi iniciada.

#### Versão 206 · troca de conta no Moto G34 5G · 27/12/2026

- O ADB registrou o mesmo processo (PID 17582) durante toda a troca. A conta compradora estava em `VERIFIED` às 22h37min55s. **Trocar conta Google** abriu o seletor do Google.
- Ao selecionar a conta alternativa, o painel informou que a compra pertence a outra conta (`ACCOUNT_MISMATCH` às 22h38min11s). **Testar compra** permaneceu desativado e **Entrar com Google** ficou disponível.
- Usamos **Entrar com Google** para voltar à conta compradora. Às 22h38min33s, o painel voltou a confirmar o pacote (`VERIFIED`) e exibiu **Trocar conta Google** novamente. Não tocamos em **Restaurar** nem iniciamos outra compra.

- A revalidação automática ocorreu às 22h39min03s e confirmou o pacote às 22h39min05s no mesmo processo.

#### Versão 206 · recuperação no Moto G34 5G · 27/12/2026

- O ADB confirmou a instalação de `2.0.6-fundador` pela Play Store. Na primeira abertura após atualizar a 205, o painel registrou `NO_SESSION`. O login manual da conta compradora retornou `VERIFIED` às 22h33min06s.
- Após encerrar o processo e reabrir com internet, o jogo iniciou `SESSION_RECOVER` às 22h33min25s. O Google mostrou duas contas autorizadas. Selecionamos a compradora e o pacote voltou a `VERIFIED` às 22h33min46s.
- Encerramos o processo novamente e desligamos o Wi-Fi via ADB USB. O Android confirmou ausência de rede. Às 22h34min08s, o painel exibiu “Aguardando conexão para recuperar o login Google…” com **Testar compra** desativado. Religamos o Wi-Fi às 22h34min17s, sem alterar os dados móveis.
- No mesmo processo, a reconexão disparou `SESSION_RECOVER` às 22h34min22s. Após a escolha da conta compradora, o painel confirmou o pacote às 22h34min43s. Nas duas reaberturas, a tentativa foi automática e a escolha da conta foi manual. Não tocamos em **Entrar com Google** ou **Restaurar** nessas reaberturas. Nenhuma compra foi iniciada.

#### Recuperação de sessão após a versão 205 · 27/12/2026

- Após uma validação bem-sucedida do servidor, o painel guarda apenas um indicador local de login anterior. A cada abertura, espera a janela ganhar foco e a rede ficar disponível para solicitar uma credencial nova. O indicador não concede o pacote. A compra continua sujeita à verificação do recibo pelo servidor.
- O Credential Manager recebe um pedido de seleção automática restrito a contas autorizadas. O Google pode pedir escolha quando houver várias contas ou a seleção automática estiver desativada. **Trocar conta Google** inicia a seleção manual. Cancelar a janela encerra a tentativa pendente.
- Compilação Java concluída. Os sete cenários de sessão passaram na JVM e no Moto G34 5G via ADB, incluindo abertura offline, retorno ao primeiro plano e cancelamento. No Moto também conferimos a construção dos pedidos automático e manual com as bibliotecas Android. A versão 205 instalada foi preservada. O teste isolado não solicitou tokens nem confirmou login automático com uma conta real.

#### Versão 205 · abertura sem internet no Moto G34 5G · 27/12/2026

- Encerramos o processo pelo ADB USB e desligamos o Wi-Fi. O Android confirmou ausência de rede antes e depois da abertura. Às 21h56min31s, o painel registrou `NO_SESSION`, pediu login e manteve **Testar compra** desativado.
- Religamos o Wi-Fi às 21h56min43s. Às 21h57min22s já havia rede ativa, mas a sessão continuava ausente. O painel não tentou validar o pacote automaticamente nesse intervalo. A versão 205 mantém a sessão em memória.
- Após selecionar a conta compradora em **Entrar com Google**, o mesmo processo registrou `VERIFIED` às 21h57min45s. O painel confirmou o pacote sem nova compra e sem tocar em **Restaurar**.
- A revalidação automática voltou a funcionar após o login. O ADB registrou `AUTO_REFRESH` às 21h58min15s e `VERIFIED` às 21h58min17s.

#### Versão 205 · interrupção real da internet no Moto G34 5G · 27/12/2026

- Com o pacote confirmado e a janela aberta, desligamos o Wi-Fi pelo ADB USB. O Android informou `Active default network: none` e `Network is unreachable`. Mantivemos as configurações de dados móveis.
- Às 18h10min15s, a consulta automática retornou `COMMUNICATION_ERROR`. O painel exibiu “Não foi possível consultar o servidor. Verifique a conexão e toque em Restaurar.” O botão **Restaurar** ficou disponível e **Testar compra** permaneceu desativado.
- Religamos o Wi-Fi às 18h10min17s e confirmamos a rede ativa às 18h10min25s. No mesmo processo, o próximo `AUTO_REFRESH` ocorreu às 18h10min45s, 30 segundos após o erro. O ADB registrou `VERIFIED` às 18h10min48s e o painel voltou a confirmar o pacote sem toque, novo login, reinício ou compra.

#### Versão 205 · troca de conta no Moto G34 5G · 27/12/2026

- O ADB confirmou a instalação de `2.0.5-fundador` pela Play Store. A conta compradora recebeu `VERIFIED` às 17h59min05s. Reiniciamos o app e trocamos apenas o login do painel do Fundador.
- Às 17h59min45s, a segunda conta recebeu `ACCOUNT_MISMATCH`. O painel exibiu “Esta compra está vinculada a outra conta Google. Entre com a conta usada na compra.” O botão **Testar compra** ficou desativado e **Entrar com Google** abriu o seletor de contas.
- No mesmo processo, a conta compradora voltou a receber `VERIFIED` às 18h00min09s sem tocar em **Restaurar**. O Supabase manteve um titular, um recibo ativo e dois cancelados. Nenhuma nova compra foi iniciada. A falha de comunicação foi testada anteriormente em cenário simulado.

#### Diagnóstico de titularidade após a versão 204 · 27/12/2026

- Publicamos a função `founder-test` no Supabase de testes. Somente um recibo de teste válido do produto esperado em estado `PURCHASED` com identificador de conta divergente gera HTTP 409 com `ACCOUNT_MISMATCH`. A função interrompe o fluxo antes da gravação e da confirmação no Play. Um 409 sem esse código não identifica outro titular. Recibos inválidos retornam 422. A solicitação sem credenciais retornou 401.
- O novo código Android bloqueia a compra, limpa a sessão do painel e oferece **Entrar com Google** na divergência. Falhas de rede e indisponibilidade do servidor exibem `COMMUNICATION_ERROR` e permitem **Restaurar**. A atualização automática pode tentar novamente. Respostas ambíguas continuam em `VERIFY_ERROR`.
- Passaram 9 testes Node com Play simulado e banco local PGlite, a compilação Java do painel e 23 verificações de estado na JVM e no Moto G34 5G. Pelo ADB, o aparelho também executou 5 casos sintéticos de classificação, incluindo timeout e 409 ambíguo, e o temporizador Android disparou em 30.005 ms.
- A versão 204 instalada pela Play Store continuou em `VERIFIED` na conta compradora. O teste isolado não substituiu o aplicativo. A nova mensagem ainda precisa ser validada na interface com a próxima versão interna.

#### Versão 204 · troca de conta no Moto G34 5G · 27/12/2026

- Alternamos o login Google do painel do Fundador entre sessões do app. A conta compradora retornou `VERIFIED` às 17h20. A segunda conta recebeu `VERIFY_ERROR` às 17h23, inclusive ao tocar em **Restaurar**. O painel manteve a compra desativada e não confirmou o pacote. A conta compradora voltou a receber `VERIFIED` às 17h25, sem restauração manual.
- A consulta final no Supabase encontrou um jogador, um titular, um recibo ativo e dois cancelados. Não houve nova compra. Os hashes do setor Quatia 0 e do backup permaneceram iguais. A conta da Play Store e o perfil da campanha não foram trocados.
- Os três testes de `tests/adb/founder/handler.test.mjs` passaram. A função publicada rejeita recibos de outra conta, mas o erro genérico da versão 204 não confirma a causa da recusa observada pelo ADB.

#### Versão 204 · campanha na nuvem no Moto G34 5G · 27/12/2026

- Antes da sincronização, o ADB registrou `FounderBilling VERIFIED` às 17h08. Na versão de teste, fechar o painel do Fundador e abrir **Conquistas** iniciou a autenticação do Play Games. Ao voltar ao menu, o log registrou a restauração de `orbital-unlocks-v1` e `orbital-inventory-v1`.
- No conflito de Quatia 0, escolhemos **Play Games** de 26/12 às 11h34min27s. O log confirmou `Restored orbital-sector-v1-quatia-0`. Após reiniciar, o setor ativo manteve o SHA-256 iniciado em `99658e228e2a`. O backup em `campaign-backups/orbital-sector-v1-quatia-0/` tinha o mesmo SHA-256 completo do setor local de 27/12 às 17h04, iniciado em `c49dd05c933e`. Também guardamos uma cópia antes da escolha no computador.
- Ao reabrir a versão 204, o painel do Fundador pediu login (`NO_SESSION`). Com a mesma conta de teste, o ADB registrou `VERIFY` e `VERIFIED` às 17h19. O painel confirmou o pacote e manteve **Testar compra** desativado, sem tocar em **Restaurar** ou fazer outra compra.

#### Versão 204 · recuperação no segundo aparelho · 27/12/2026

- [x] Confirmar HTTP 200 em `founder-test` no login, na consulta automática e na restauração manual. Os oito testes de [CampaignCloudTest](../tests/src/test/java/CampaignCloudTest.java) passaram na JVM sem falhas ou testes ignorados. A restauração rejeitou `founder_test` tanto no inventário quanto nos desbloqueios e preservou os perfis originais.
- [x] No Moto G34 5G conectado por USB, confirmar a instalação pela Play Store e selecionar a mesma conta de teste do primeiro aparelho. Sem importar a campanha, o jogo registrou VERIFIED às 16h40min22s e desativou **Testar compra**. A pasta externa do app continha configurações e logs, sem pasta de saves.
- [x] Observar AUTO_REFRESH seguido de VERIFIED às 16h40min54s. Tocar em **Restaurar** e conferir nova validação às 16h40min58s. Antes e depois, a comparação dos recibos e vínculos com o jogador no Supabase confirmou o mesmo PURCHASED e os mesmos dois CANCELLED. Nenhuma compra adicional.
- [x] Executar oito testes locais do servidor. O [teste de isolamento](../tests/adb/founder/handler.test.mjs) confirmou que o servidor rejeita campos de campanha, inventário, desbloqueios ou propriedade declarada pelo cliente antes de acessar o banco, com ou sem token de compra.
- O Moto G34 5G recuperou o pacote sem o save do primeiro aparelho. Depois de fazer backup, importamos por ADB o setor local Quatia 0 de teste e seus metadados, preservando as 31 configurações existentes. Nenhum save do jogador foi substituído.
- Após a importação, o login com a mesma conta e o botão **Restaurar** confirmaram a compra (`VERIFIED` às 17h04 e 17h05). O Supabase manteve os mesmos três recibos, um `PURCHASED` e dois `CANCELLED`, com `owned=true` para a conta.
- Na segunda abertura, o jogo pediu login (`NO_SESSION`). Após selecionar a mesma conta, confirmou o pacote às 17h07 sem tocar em **Restaurar** e manteve **Testar compra** desabilitado. O SHA-256 do arquivo do setor e os 592 bytes de metadados permaneceram iguais. O [teste de campanha](../tests/adb/founder/README.md) cobriu a importação local, sem jogar o setor ou sincronizar saves na nuvem.

#### Reembolsos automáticos · ambiente de teste · 21/12/2026

- [x] Publicar [founder-notifications](../supabase/functions/founder-notifications/index.ts) no projeto orbital-testes. Cadastrar os três parâmetros de push do [roteiro](../tests/adb/founder/README.md). Validar a identidade Google dentro da função. O endpoint passou de 404 para ativo, com GET 405, POST sem token 401 e token inválido 401. A consulta agregada ao banco mostrou exatamente um recibo PURCHASED. A compra estava ativa nessa etapa.
- [x] Testar localmente as duas funções com Deno e sete casos em Node com PGlite e Google Play simulado. Três testes de configuração com gcloud simulado. Oito verificações de reconciliação passaram na JVM e no ADB. Nenhum reembolso iniciado.
- [x] Preparar [configuração do Pub/Sub](../tests/adb/founder/setup-founder.py) com tópico, assinatura autenticada, novas tentativas e fila de falhas. O objetivo é revogar a propriedade após um cancelamento confirmado pelo Google, sem solicitar devoluções de dinheiro.
- [x] Confirmar a entrega pelo Pub/Sub. Em 21/12, os dois diagnósticos do Play Console geraram TEST_RECEIVED e HTTP 204. O único recibo permaneceu PURCHASED até o reembolso.
- [x] Validar a revogação automática após o reembolso manual com **Remover titularidade**. Às 17h21min51s de Brasília, founder-notifications registrou CANCELLATION_RECORDED e respondeu HTTP 204. Antes de interagir com o Android, o único recibo já estava CANCELLED.
- [x] Validar a versão 203 pelo ADB `$env:ORBITAL_ADB_DEVICE`. Após reiniciar sem limpar os dados e entrar com a conta de teste, a consulta inicial e a ação **Restaurar** retornaram QUERY → inventory=0 → VERIFY → READY. **Testar compra** ficou disponível. O banco manteve um recibo CANCELLED e `has_founder_test` retornou false. Nenhuma nova compra.
- [x] Corrigir a janela que permanecia em VERIFIED na 203. [FounderWatch](../tests/adb/founder/billing/FounderWatch.java) agenda a revalidação pelo Play e pelo Supabase a cada 30 segundos após confirmação, adia sem foco e cancela ao fechar ou chegar a READY.
- [x] Executar 20 verificações na JVM e as mesmas 20 no Android 9 pelo ADB `$env:ORBITAL_ADB_DEVICE`. Com estados simulados e fila Android real, o agendamento disparou em 30.030 ms. O callback cancelado não executou. A versão 203 da Play Store foi preservada.
- [x] Validar o [cenário com a janela aberta](../tests/adb/founder/README.md) na versão interna 204 em 27/12/2026. Após o reembolso com remoção de titularidade, o Supabase registrou CANCELLATION_RECORDED às 12h24min02s (Brasília) e respondeu HTTP 204. Os dois recibos ficaram CANCELLED e `has_founder_test` retornou false.
- [x] Confirmar pelo ADB `$env:ORBITAL_ADB_DEVICE` que a janela aberta passou de VERIFIED para READY no mesmo processo, sem tocar em **Restaurar**. Às 12h24min06s o log mostrou AUTO_REFRESH → QUERY → consulta ao catálogo → VERIFY. Às 12h24min07s o jogo entrou em READY e a tela mostrou **Testar compra** disponível. Não houve nova consulta automática nos 40 segundos seguintes. O intervalo de cerca de cinco segundos entre o registro e a atualização corresponde a este teste e depende do momento do próximo ciclo de 30 segundos.
- [x] Executar os sete testes locais do servidor e o [teste de repetição no Supabase](../tests/adb/founder/replay.sql). Para cada recibo cancelado, a função publicada recusou reativação após dois CANCELLED, um PURCHASED e um PENDING. Após ROLLBACK, os dois recibos continuaram CANCELLED e a propriedade permaneceu falsa.
- [x] Validar o reenvio de [duas notificações equivalentes](../tests/adb/founder/replay-founder.py) pelo Pub/Sub em 27/12/2026. Às 12h42min37s (Brasília), `founder-notifications` registrou dois eventos `CANCELLATION_RECORDED` e respondeu HTTP 204 às duas requisições. A consulta posterior ao Supabase confirmou exatamente dois recibos `CANCELLED` e `has_founder_test` falso para ambos os registros. O reenvio não duplicou recibos nem reativou o pacote.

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

Para reproduzir, executar [Build-Stability.ps1](../tests/adb/stability/Build-Stability.ps1) e [Run-Stability.ps1](../tests/adb/stability/Run-Stability.ps1) com `-Serial $env:ORBITAL_ADB_DEVICE -Adb D:/Android/Sdk/platform-tools/adb.exe -Cycles 1`. Reinstalar pelo executor a cada ensaio para reiniciar o processo. Passar os arquivos `stability.log` ao [comparador](../tests/adb/stability/cold_scenes.py), primeiro a referência e depois as repetições da mesma versão. Os valores são máximos por janela, em milissegundos. A fábrica dura 22 s, o mapa 15 s e cada viagem 21 s.

**Resultado de 20/12/2026** — Android 9 x86_64, 1600 × 900, ADB `$env:ORBITAL_ADB_DEVICE`. Uma referência e três execuções finais com reinstalação, mesma sequência e verificação de saldos. Cada execução final durou 100 s. Os nove fretes terminaram com abertura e liberação das cenas. Nenhuma das 15 janelas finais apresentou pausas de 100 ms ou mais.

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

- [x] Medir e corrigir a abertura imediata da campanha em Lúmen no ADB `$env:ORBITAL_ADB_DEVICE` em 20/12/2026. Na compilação isolada, a saída de core e annotations usa `build-stability-p9-menu-map` para preservar a profundidade de diretórios esperada pelo gerador de recursos. Passaram 92 testes JVM em 21 suítes, incluindo pedido único, consumo, descarte e executor indisponível.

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

**20/12/2026 — Lúmen, BlueStacks Android 9 x86_64, ADB `$env:ORBITAL_ADB_DEVICE`.** Uma referência com medição por camada e três reinstalações com a otimização, todas com `-Immediate`. Tempos em milissegundos.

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

**Resultados no BlueStacks Android 9 x86_64, ADB `$env:ORBITAL_ADB_DEVICE`**. A tabela compara a referência instrumentada e três reinstalações com `-Immediate`. Tempos em milissegundos.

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
- [x] Validar as duas janelas de partida em Lúmen no BlueStacks Android 9 x86_64, ADB `$env:ORBITAL_ADB_DEVICE`, em 20/12/2026. Cada linha corrigida mostra a mediana de três reinstalações. Cada referência corresponde a uma execução sem o ajuste. Tempos em milissegundos.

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
- [x] Repetir no ADB `$env:ORBITAL_ADB_DEVICE` com `-Launch early -Cycles 1` e reinstalação. [StabilityFlight](../tests/adb/StabilityFlight.java) guarda o maior intervalo encerrado entre 10 e 12 s (`middle`) e o maior com desenho da cena após 1 s (`moving`). Cada amostra inclui tempo de CPU da thread, tempo de desenho e varredura no mesmo intervalo, fase e troca de fase. Os tempos se sobrepõem. A saída é formatada após a medição. O executor também preserva avisos de coleta de memória, quando disponíveis.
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

- [x] Medir a abertura sem setor de campanha. Executar [Run-Stability.ps1](../tests/adb/stability/Run-Stability.ps1) com `-Serial $env:ORBITAL_ADB_DEVICE -Adb D:/Android/Sdk/platform-tools/adb.exe -Cycles 1 -MenuMap`. O [ensaio](../tests/adb/StabilityMenuMap.java) chama a ação do menu `ui.planet.show()` após a tela inicial e usa `viewPlanet` como os botões laterais. Não simula os toques do jogador. Lúmen e Krios-0 são desbloqueados apenas no pacote isolado. Cada tela fica aberta por cinco segundos.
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
./tests/adb/stability/Run-Stability.ps1 -Serial $env:ORBITAL_ADB_DEVICE -Adb D:/Android/Sdk/platform-tools/adb.exe -Startup compat
```

**Resultados de 20/12/2026 no ADB `$env:ORBITAL_ADB_DEVICE`**. APK debug isolado, Android 9 x86_64, instalação nova em cada execução.

- [x] Dez ensaios `-Startup compat` entre 163851 e 164139 confirmaram `hwui=false`, política válida e OpenGL ES 3.2 ativo. A mediana entre a entrada de `AndroidLauncher.onCreate` e `ClientLoadEvent` foi de 5.546 ms, com mínimo de 4.063 e máximo de 6.715 ms. A medida exclui a criação do processo e não estima o custo da mudança sem uma série de controle.
- [x] Ensaio 164152 com `-MenuMap`. As cinco telas passaram. Pico de 40,50 ms na visão geral e de até 17,05 ms nas seleções de planeta. A captura de Lúmen confirmou o desenho 3D e a interface.
- [x] Ensaio 164241 com `-Immediate`. Mapa em campanha com pico de 46,54 ms, três viagens com picos de 23,27, 18,11 e 15,97 ms e saldos conferidos. Nenhum aborto nativo nas 12 inicializações. O executor removeu o pacote de teste e preservou o aplicativo debug.
- [ ] A falha original foi intermitente. A mitigação evita o caminho acelerado da janela neste ambiente, sem demonstrar a eliminação da causa no sistema. Verificar a janela acelerada em outro Android e repetir em ARM64 físico. O APK de estabilidade atual exige x86_64. O teste isolado não valida o login normal do Google Play Games. Revisar os efeitos e o modelo de carga se os picos persistirem.

#### Tempo total de inicialização no Android

- [x] Ampliar `-Startup compat`. O executor lê `/proc/uptime` no aparelho imediatamente antes de `am start`. O APK usa `elapsedRealtime` para medir até o fim do primeiro desenho da interface (`Trigger.uiDrawEnd`). O campo `startupMs` inclui a criação do processo, a atividade, a carga do cliente e o primeiro desenho da tela de boas-vindas. A precisão do início é de cerca de 10 ms. Não inclui a instalação, o tempo até o toque do jogador, a apresentação física do quadro nem o login normal do Play Games. O marcador antigo `loadedMs` mede apenas de `onCreate` a `ClientLoadEvent`.
- [x] Referências de 20/12/2026 em cinco instalações limpas no ADB `$env:ORBITAL_ADB_DEVICE`. Ensaios 171351, 171412, 171427, 171442 e 171457. Mediana total de 6.699 ms. O processamento das prévias pendentes consumiu 1.387 ms na mediana.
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

Para reproduzir, executar `tests/adb/stability/Run-Stability.ps1 -Startup compat -Serial $env:ORBITAL_ADB_DEVICE` e alternar com `-SerialAtlas` no mesmo APK de teste. O controle desliga a antecipação. O tempo do atlas vai da consulta das dependências à montagem e exclui trabalho antecipado antes dessa consulta. A espera inclui leitura, decodificação e espera pela fila. O envio mede o tempo na CPU dentro de `loadSync`. O pico residente vem de `VmHWM` até a primeira interface.

**Medições em 20/12/2026 no BlueStacks x86_64, ADB $env:ORBITAL_ADB_DEVICE**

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

**BlueStacks x86_64 · 20/12/2026 · $env:ORBITAL_ADB_DEVICE**

Cinco pares alternados no mesmo APK isolado, após a conclusão do Gradle. Todas as dez inicializações passaram com cinco páginas e duas imagens antecipadas. Logs em `android/build/stability-p9/run-20261220-210226` até `run-20261220-210456`. Usar `Run-Stability.ps1 -Startup compat -Serial $env:ORBITAL_ADB_DEVICE` com e sem `-ArcUpload`.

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
- [x] Aprovar 109 testes JVM em 23 suítes e validar 12 inicializações no mesmo APK. Seis pares, invertendo a ordem a cada par, no BlueStacks x86_64 em 20/12/2026 (`$env:ORBITAL_ADB_DEVICE`). Logs de `run-20261220-215044` até `run-20261220-215331`. Cada execução registrou cinco páginas e duas imagens antecipadas.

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

Para reproduzir, usar `tests/adb/stability/Run-Stability.ps1 -Startup compat -Serial $env:ORBITAL_ADB_DEVICE`. O parâmetro `-AtlasRows` aceita `allPages` (padrão), `firstPage` ou `largePages` no APK isolado. Usar `-ArcUpload` separadamente para desligar as faixas. A compilação de estabilidade usa cache próprio do Gradle para evitar interferência de outros builds.

- [x] Validar o padrão final com cinco aberturas do mapa pelo menu (máximo de 62,39 ms em `run-20261220-220740`) e campanha com mapa solicitado após 253 ms e três entregas em 78 s (`run-20261220-220825`). Inspeção visual de Quatia e da fábrica.
- [ ] Repetir a comparação em ARM64 físico antes de generalizar o resultado do emulador.

#### Pico de 62,39 ms na abertura pelo menu · semana 13

- [x] Revisar `run-20261220-220740`. A janela de cinco segundos teve um quadro de 62,39 ms e p99 de 7,4 ms. Os tempos iniciais incluíram 7,92 ms na abertura, 16,32 ms nos corpos opacos, 9,57 ms na passagem transparente e 14,05 ms no portal. O registro antigo não identifica qual quadro atingiu o máximo.
- [x] Repetir três vezes antes da intervenção em `$env:ORBITAL_ADB_DEVICE`. Máximos de 55,34, 44,97 e 46,33 ms na visão geral. Os três percursos de cinco telas passaram.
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

**20/12/2026 · BlueStacks Android 9 x86_64 · $env:ORBITAL_ADB_DEVICE**

Executar `tests/adb/stability/Run-Stability.ps1 -MenuMap -Cycles 1 -Serial $env:ORBITAL_ADB_DEVICE` com e sem `-GroupedMenu`. Logs em `android/build/stability-p9`, de `run-20261220-225753` até `run-20261220-230339`.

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

Os marcos de contrato distinguem aceite, entrega integral da meta e resgate da recompensa. Contam instalações, sem associar os três eventos a uma única oferta. Interesse na prévia não mede conversão paga. Para reproduzir o cenário isolado, compilar com [Build-Founder.ps1](../tests/adb/founder/Build-Founder.ps1) usando `-Review` e executar [Run-Founder.ps1](../tests/adb/founder/Run-Founder.ps1) com `-Review -Serial $env:ORBITAL_ADB_DEVICE -Adb D:/Android/Sdk/platform-tools/adb.exe`. O modo de revisão não abre o checkout.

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

- **19/12/2026 · Semana 13 · ADB** — APK isolado 2.0.1-debug no Android 9 x86_64, `$env:ORBITAL_ADB_DEVICE`. [ReviewCheckpoint](../tests/adb/ReviewCheckpoint.java) validou entrega parcial de 100 e complemento de 200 cobres no contrato de abastecimento. Uma recompensa de 75 chumbos e dois fretes de 10 cobres deixaram 680 cobres na origem e 120 no destino. O segundo resgate foi recusado. A reabertura preservou os horários. O relatório de prévia e interesse foi lido em `android/build/preview-p10/review.properties`. A análise gerou `review.md` no mesmo diretório e excluiu a única instalação dos denominadores porque D0 ainda estava aberto. O executor removeu o pacote temporário.

- **19/12/2026 · Prioridade 10 · Segundo alvo e notificações** — Android 9 x86_64, 1600 × 900, Play Store 55.1.11, ADB `$env:ORBITAL_ADB_DEVICE`. Prévia, registro opcional, persistência, inventário e bloqueio do checkout verificados. O catálogo respondeu sem retornar o produto. Nenhuma cobrança ou concessão. APK isolado removido. Os relatórios apontaram 83 testes JVM em 18 suítes sem falhas ou testes ignorados. Cinco testes Node passaram e o Deno validou as duas funções. As mensagens do Pub/Sub e as respostas do Android Publisher foram simuladas nos testes locais. Não houve implantação remota.

- **18/12/2026 · Prioridade 10 · Google Play Billing 9.2.1** — APK de teste em `192.0.2.10:45349`, Android 14 x86_64, Play Store 52.4.41. Prévia, persistência, inventário e bloqueio do botão verificados. Catálogo indisponível nas três tentativas. Nenhuma transação iniciada. Pacote de teste removido após o ensaio. A execução JVM sem cache passou em 83 testes de 18 suítes, sem falhas ou testes ignorados. Três testes Node passaram com PGlite e respostas simuladas, incluindo rejeição de contas e produtos indevidos. O Deno validou os tipos da função, sem implantação no Supabase.

- **18/12/2026 · Prioridade 10 · ADB** — PASS no alvo `192.0.2.10:45349`. Sem registro com métricas desativadas. Com a opção ativa, o evento de prévia precedeu o de interesse. O primeiro ensaio revelou que a tela voltava a oferecer o botão após reiniciar. Após a correção, o horário persistiu e a captura confirmou o agradecimento. O executor removeu `com.orbital.peterson.foundertest`. Não houve transação.
- **18/12/2026 · Prioridade 10 · JVM e backend** — 83 testes em 18 suítes sem falhas ou testes ignorados. Um teste adicional em Node e PGlite verificou permissão, identidade, pendência, confirmação com falha e repetição, cancelamento, reenvio tardio e nova compra com outro token. Sem implantação remota ou acesso a recibos reais.

- **18/12/2026 · Prioridade 9 · ADB** — Referência de 30 min 01 s, comparação de 5 min e repetição final de 30 min 01 s em `192.0.2.10:45349`. Os três testes terminaram com PASS, 117 entregas verificadas no total e remoção do pacote isolado. Resultados na Semana 1.

- **18/12/2026 · Prioridade 9 · JVM** — 82 testes em 18 suítes, sem falhas ou testes ignorados. [MapPreviewStabilityTest](../tests/src/test/java/MapPreviewStabilityTest.java) reproduziu 57 falhas em 209 mapas. Após ler somente os dados comuns das construções nas prévias, incluindo o formato antigo de Canyon, todas as miniaturas foram geradas. A leitura completa dos saves continua no caminho normal. [StabilityProbeTest](../tests/src/test/java/StabilityProbeTest.java) cobre os tempos e [VoyageGeometryTest](../tests/src/test/java/orbital/graphics/g3d/VoyageGeometryTest.java) verifica os índices e o limite do cache.

- **18/12/2026 · Prioridade 8 · ADB** — [ContractsCheckpoint](../tests/adb/ContractsCheckpoint.java) em pacote isolado no BlueStacks x86_64, `$env:ORBITAL_ADB_DEVICE`. O cenário abriu o Comando Planetário de Quatia e os contratos foram operados por toques. O primeiro processo entregou 50 de cobre e 50 de chumbo. O segundo restaurou as duas entregas e antecipou apenas o início de Urgência para simular vencimento. Recuperar devolveu os 50 de chumbo. Após nova tentativa, as três metas e resgates foram concluídos. No terceiro processo, os três recibos continuaram marcados e o saldo de cobre / chumbo / grafite passou de 500 / 200 / 100 iniciais a 500 / 125 / 0 finais, global zero. O cenário recriou o mapa de teste e recarregou os dados persistidos do setor. Sem autenticação Play Games, aparelho ARM ou medição de D7 e D30.

- **18/12/2026 · Prioridade 8 · JVM** — 76 testes em 15 suítes, sem falhas ou testes ignorados. [LocalContractTest](../tests/src/test/java/LocalContractTest.java) cobre entrega parcial, restauração, bloqueios de saldo e capacidade, relógio recuado, prazo exato, recuperação parcial, nova tentativa e resgate único. [CampaignCloudTest](../tests/src/test/java/CampaignCloudTest.java) restaura duas vezes uma cópia local com progresso e recibo, aceita o formato antigo sem contratos e rejeita um resgate sem meta cumprida.

- **18/12/2026 · Prioridade 7 · Visual** — A primeira versão do indicador não ficou legível no mapa. Após desenhar acima do bloco com fundo escuro, o cenário `visual` exibiu 1, 2, 10 e 20 segmentos nas quatro brocas dos níveis 5, 10, 50 e 100. As 14 suítes voltaram a passar na compilação final. Validação restrita ao BlueStacks x86_64, sem medição de D7 ou abandono em jogadores reais.

- **18/12/2026 · Prioridade 7 · ADB** — [EvolutionCheckpoint](../tests/adb/EvolutionCheckpoint.java) abriu a lista de evolução em um mundo de teste no BlueStacks x86_64 em `$env:ORBITAL_ADB_DEVICE`. Os toques na lista, prévia e confirmação foram feitos via ADB. Com 1 de cobre, o lote de duas Duo ficou desabilitado. Com 1.000, o início debitou 526 e manteve 474 até o fim. As duas torres concluíram os níveis 2, 3, 4 e 5 após 3,5, 7,5, 12 e 17 segundos. O próximo botão passou ao nível 10. A prévia da Broca Planetária de 9 para 10 exibiu 7,5 s, quatro recursos e recarga de 90 para 101. A retomada de save foi exercitada na JVM.

- **18/12/2026 · Prioridade 7 · JVM** — 71 testes em 14 suítes, sem falhas ou testes ignorados. [EvolutionBatchTest](../tests/src/test/java/EvolutionBatchTest.java) simula os seis marcos, verifica grupo misto, saldo insuficiente, confirmação repetida, orçamento desatualizado, salvamento durante o nível 2, retomada sem novo débito, liberação de Lúmen e Gargântua nos níveis concluídos 2 e 3 e recarga real de depósito com limite.

- **18/12/2026 · Prioridade 6 · Entrega automática** — Na compilação final, o cenário `ui-route` retomou a campanha após o envio pelo painel. A construção atualizou a seleção de carga para 900 de cobre. A viagem pelo corredor levou 12,03 s para 12 s previstos. Após reiniciar, `inspect` confirmou origem / trânsito / destino em 400 / 0 / 600, tanque 91, corredor mantido, um recibo e global zero. No cenário `ui-empty`, a reabertura mostrou 8 de combustível recuperados sem envio. O teste usa [FreightCheckpoint](../tests/adb/FreightCheckpoint.java) e [FreightUiCheckpoint](../tests/adb/FreightUiCheckpoint.java) em APK isolado. A distância interplanetária foi testada na JVM. Faltam validação em ARM, medição de reutilização e testes de trajetórias sobrepostas no mapa.

- **18/12/2026 · Prioridade 6 · ADB** — BlueStacks x86_64 em `$env:ORBITAL_ADB_DEVICE`, pacote separado, dois setores de Lúmen. Com tanque vazio, as duas opções de envio ficaram bloqueadas. A tela passou de 0 a 1 de combustível sem viagem. Para 500 de cobre, a direta indicou 153 u / 16 s / 12 de combustível, a econômica 184 u / 19 s / 10 e o corredor 115 u / 12 s / 9. Construir consumiu 100 de cobre. Após reiniciar com a campanha pausada, a viagem manteve corredor, distância e combustível. A tentativa de entrega pelo teste gerou um recibo, com 400 na origem, 600 no destino e inventário global inalterado.

- **18/12/2026 · Prioridade 6 · JVM** — 63 testes em 11 suítes, sem falhas ou testes ignorados. [FreightRecoveryTest](../tests/src/test/java/FreightRecoveryTest.java) verifica a cobrança sobre a carga real, envio duplicado recusado, recarga local, comparação interplanetária e corredor unidirecional persistente com desconto único. [CampaignCloudTest](../tests/src/test/java/CampaignCloudTest.java) verifica o tanque de saves antigos, rejeição de saldo acima de 100 e restauração local repetida de combustível, corredor e viagem.

- **18/12/2026 · Prioridade 5 · ADB** — BlueStacks x86_64 em `$env:ORBITAL_ADB_DEVICE`, pacote isolado. A primeira tentativa encontrou a central sem entidade. Após a correção, o cenário acionou `CommandBuild.tapped()` em campanha pausada e os botões foram tocados via ADB. O painel e a viagem 3D mostraram déficits de 250 no destino e 50 na origem. O botão desabilitado não abriu a confirmação. Com espaço na origem, cancelar manteve 700 / 300 / 100 (origem / trânsito / destino). Confirmar a devolução de 300 de cobre para Lúmen #0 resultou em 1.000 / 0 / 100, inclusive após reiniciar o processo, sem pendência e sem mudança no inventário global. A seleção manual da central no mapa e aparelho ARM não foram testados.

- **18/12/2026 · Prioridade 5 · JVM** — 59 testes em 11 suítes, sem falhas ou testes ignorados. [FreightRecoveryTest](../tests/src/test/java/FreightRecoveryTest.java) cobre a capacidade exata, o déficit de uma unidade, a falta simultânea de espaço, a base ausente e a distinção entre destino perdido e carga inválida.

- **18/12/2026 · Prioridade 4** — 55 testes passaram em 11 suítes, incluindo 13 de retorno offline. No BlueStacks x86_64 via ADB em `$env:ORBITAL_ADB_DEVICE`, o pacote isolado simulou 12 h de ausência com 4 h de produção. Entraram 100 de cobre e 720 de chumbo. O botão selecionou Lúmen #1 no mapa (14.300 unidades sem espaço contra 3.600 em Quatia #0). Com ambos os estoques cheios, o aviso apareceu mesmo sem entrada. Na reabertura imediata, o aviso não se repetiu e os saldos permaneceram iguais. Ainda faltam medir D1 em uso real e validar em aparelho ARM.

| Revisão | Evidência | Resultado |
|---|---|---|
| Inicial | Leitura dos arquivos vinculados | Inventário técnico e propostas registrados. Validações operacionais permanecem abertas. |
| P0 nº 3 · ADB · 17/12/2026 | [FreightCheckpoint](../tests/adb/FreightCheckpoint.java) no BlueStacks x86_64, pacote de teste isolado e removido após validação | 13 processos na repetição final com dois saves de Lumen. Origem / trânsito / destino passaram de 1.000 / 0 / 100 a 700 / 300 / 100 e 700 / 0 / 400. Duas tentativas de concluir a viagem mantiveram um único recibo no destino. Segundo envio bloqueado em 400 / 300 / 400 e devolvido para 700 / 0 / 400. Total 1.100, inventário global inalterado. O teste forçou a persistência entre crédito e baixa e encerrou o processo entre etapas. Não simulou falha física durante a escrita nem autenticação externa. |
| P0 nº 3 · JVM | [FreightRecoveryTest](../tests/src/test/java/FreightRecoveryTest.java), [FreightTripTest](../tests/src/test/java/FreightTripTest.java) e [CampaignCloudTest](../tests/src/test/java/CampaignCloudTest.java) | 42 testes em 9 suítes, sem falhas ou pulos após a correção da substituição de arquivo existente no Windows. A seleção de inventários foi exercitada com snapshots locais. |
| P0 nº 2 · 17/12/2026 | 44 testes JVM em 9 suítes, incluindo QuatiaMilestonesTest e DrillModuleTest. Nenhuma falha ou teste ignorado. | BlueStacks x86_64, 1600 × 900, instalação isolada. Mapa Estelar destacado, pouso sem login, movimento, mineração contínua e crédito de cobre observados (100 → 117). O guia apresentou Gier e fila vazia, retomou no mesmo ponto após reinício e permitiu avançar ou pular. O teste automatizado não mede o tempo de aprendizado de iniciantes. |
| P0 nº 1 · ADB · 17/12/2026 | BlueStacks, pacote isolado com ponte EOS pré-compilada | Após pular, somente o início foi registrado. Ao refazer o guia, o horário inicial permaneceu e foram adicionados conclusão e lançamento. Capturas do relatório antes e depois do reinício e após desativar e reativar tiveram SHA-256 idêntico. Pacote de teste removido. |
| P0 nº 1 · 17/12/2026 | [CampaignFunnelTest](../tests/src/test/java/CampaignFunnelTest.java) e [ColonyNetworkTest](../tests/src/test/java/ColonyNetworkTest.java) | 32 testes JVM em 7 suítes, sem falhas ou pulos. Inclui 3 testes do funil com relógio simulado, reabertura, mudança de grupo, coleta desativada, depósito manual, esteira e frete bloqueado seguido de entrega. Estoques, custo, duração e desbloqueio comparados nos cenários de teste. Validação em Android e agregação externa permanecem fora desta execução. |
