# Orbital — Expansão do universo e gestão das colônias

Registro de design de 15/12/2026. A seção 1 reúne decisões confirmadas. A seção 2 descreve a base anterior à expansão. As seções 3 a 10 preservam as ideias e propostas. A seção 11 registra a primeira implementação e seus limites.

## 1. Decisões confirmadas

| Decisão | Consequência para o jogador |
|---|---|
| Inventário híbrido | A campanha mantém recursos locais e um inventário global. Ainda falta definir quais operações podem consumir cada estoque. |
| Administração por corpo celeste | No primeiro setor de cada corpo colonizado, o jogador poderá construir uma central para acompanhar o estado de cada setor e administrar os demais setores daquele corpo. |
| Administração interplanetária | Uma segunda construção, maior, permitirá gerenciar os outros corpos celestes. |

Os nomes das centrais, seus tamanhos, níveis, custos, limites e requisitos de energia continuam em aberto.

## 2. O que já existe no projeto

| Sistema | Comportamento observado | Referência |
|---|---|---|
| Descobertas | Concluir qualquer plataforma de Expedição libera Gier. A avançada também libera Krios-0 ao ser construída e Gargantua no nível 3. O nível 2 não tem desbloqueio próprio nessa rotina. As descobertas persistem. | [LaunchPadProgression.java](../core/src/orbital/game/LaunchPadProgression.java) |
| Destinos | Quatia, Krios-0, Gier e Gargantua têm características distintas. Gier é o destino da expedição temporária. | [Planets.java](../core/src/orbital/content/Planets.java) e [ExpeditionClock.java](../core/src/orbital/game/ExpeditionClock.java) |
| Inventário | Na campanha local, a construção pode usar primeiro o núcleo e completar o custo com o estoque global. A consulta ao saldo global para esse pagamento retorna zero em rede. | [GlobalInventory.java](../core/src/orbital/game/GlobalInventory.java) |
| Administração e transporte | Há estatísticas por setor e registros de produção, importação e exportação. A seleção de destino entre setores restringe a escolha ao mesmo planeta. | [PlanetDialog.java](../core/src/orbital/ui/dialogs/PlanetDialog.java), [SectorInfo.java](../core/src/orbital/game/SectorInfo.java) e [LaunchPad.java](../core/src/orbital/world/blocks/campaign/LaunchPad.java) |
| Mineração | Quatia tem reservas finitas. A perfuradora interplanetária pode restaurar depósitos próximos. | [OreReserves.java](../core/src/orbital/engine/world/OreReserves.java) e [InterplanetaryDrill.java](../core/src/orbital/world/blocks/production/InterplanetaryDrill.java) |
| Ausência | A produção usa médias registradas e espaço disponível no setor. Os limites são 4, 8, 12, 18, 24 e 48 horas. A rotina não simula uma cadeia completa de viagens e consumo de reservas. | [OfflineProgression.java](../core/src/orbital/game/OfflineProgression.java) |

## 3. Ideias apresentadas pelo jogador

- Liberar pelo menos um corpo explorável em cada um dos 100 níveis da Expedição e incluir luas em órbita dos planetas.
- Avaliar recursos exclusivos por corpo celeste e compartilhamento de recursos entre mundos.
- Permitir que o proprietário convide amigos para o próprio universo.
- Mostrar a viagem das naves desde o setor de origem, passando pela saída do corpo celeste, até a chegada ao destino.

Essas ideias orientam as recomendações abaixo. As regras específicas ainda dependem de aprovação.

## 4. Como administrar as colônias

**Centro de Comando Planetário** é o nome sugerido para a central local. O primeiro setor seria a capital. Cada lua colonizável teria sua própria central. O jogador poderia consultar a central pelo Mapa Estelar depois de construí-la.

Na lista de setores, mostrar nome, situação, produção líquida por minuto, energia, ocupação do estoque e horário da última atualização. Ordenar por problemas e permitir abrir o setor com um toque. Nos detalhes, mostrar reservas minerais, fábricas paradas, melhorias, importações e exportações. Usar texto e ícones junto das cores. Identificar valores estimados em setores inativos.

**Centro de Comando Interplanetário** é o nome sugerido para a construção maior. Recomenda-se instalá-la na capital de Quatia. A tela agruparia planetas e luas por sistema, com saldo por recurso, rotas, cargas em trânsito e alertas. Tocar em um corpo abriria sua central local.

Exemplo de uso no celular

1. A central interplanetária mostra duas colônias com falta de silício.
2. O jogador abre Quatia, identifica o setor com excedente e define uma reserva mínima.
3. Seleciona a lua de destino, autoriza a entrega e acompanha a nave.
4. Ao receber a carga, o setor atualiza o estoque e reavalia o alerta.

Começar com consulta e navegação. Depois liberar transferências, regras automáticas, controle de fábricas e melhorias remotas. Governadores virtuais poderiam ser funções das centrais, com autonomia configurável. Se uma central for destruída, preservar bases, descobertas, estoques e configurações. Suspender apenas os comandos remotos dependentes dela até a reconstrução.

## 5. Expedição, luas e recursos exclusivos

Preservar os desbloqueios atuais e preencher o nível 2 com a primeira lua de Quatia. O nome provisório é Lúmen. Dar às luas menos setores e permitir bases completas onde o ambiente comportar colonização. Separar mundos permanentes de destinos temporários como Gier.

| Níveis propostos | Foco de exploração |
|---|---|
| 1–10 | Destinos atuais, primeiras luas e asteroides |
| 11–20 | Mundos congelados, vulcânicos e oceânicos |
| 21–30 | Gigantes gasosos, anéis e grupos de luas |
| 31–40 | Novos sistemas estelares e rotas longas |
| 41–50 | Ambientes extremos e infraestrutura especializada |
| 51–60 | Ruínas e estações abandonadas |
| 61–70 | Planetas errantes e estrelas mortas |
| 71–80 | Nebulosas, pulsares e sistemas binários |
| 81–90 | Singularidades e matéria exótica |
| 91–100 | Sistemas ocultos e possível portal para outra galáxia |

Um Atlas Estelar poderia registrar sinais detectados, destinos descobertos, visitas e colônias. Integrar a descoberta ao [escaneamento espacial](ESCANEAMENTO_ESPACIAL.md). Reservar descobertas especiais para múltiplos de cinco e marcos maiores para múltiplos de dez. A lista individual dos 100 níveis ainda precisa ser definida.

Manter materiais básicos acessíveis para iniciar uma base. Testar um recurso característico por destino, que pode ser minério, cristal, gás ou líquido. Antes de ampliar o catálogo, verificar se cada material tem aplicações úteis. Por exemplo, combinar Kryonita de Krios-0 e Vulcanita de um mundo vulcânico para produzir uma liga termoestável. Nomes e receitas são ilustrativos.

Se uma evolução exigir material exclusivo, sua fonte deve estar acessível antes da evolução. Prever recuperação de depósitos ou novas expedições para evitar bloquear a campanha. O jogador deve conseguir progredir sozinho.

## 6. Compartilhamento e transporte

Manter o estoque físico em cada setor e o inventário pessoal global separado. Os totais planetário e interplanetário seriam consultas consolidadas. Somar um estoque a um relatório não cria outra cópia dos itens. Recomenda-se manter o pagamento híbrido de construções na campanha local e abastecer fábricas com recursos entregues ao setor.

Oferecer entrega manual, rota periódica e distribuição automática de excedentes. Cada rota teria origem, destino, item, reserva mínima, quantidade desejada no destino, capacidade da nave e prioridade. Considerar combustível, distância, tempo de viagem e carga de retorno. Avaliar um porto espacial para cargueiros e estações orbitais para redistribuição entre sistemas.

**Exemplo de transferência.** Quatia tem 12.000 unidades de cobre e deve conservar 10.000. Com espaço para 3.000 na nave e 1.500 no destino, a remessa máxima é 1.500. Após a saída, Quatia terá 10.500 e a carga aparecerá em trânsito. O destino só recebe os itens ao descarregar.

Cada viagem deve ter um identificador persistente. Reservar a carga uma vez, descontá-la na partida e registrar a entrega uma única vez, inclusive após salvar, restaurar ou reconectar. Se o depósito encher durante a viagem, manter a carga a bordo até haver espaço ou o jogador ordenar o retorno.

Para o progresso offline, conciliar viagens com os limites de produção, a disponibilidade de energia, os insumos e o esgotamento das reservas. Registrar no relatório de retorno entregas concluídas, cargas aguardando espaço e rotas interrompidas.

## 7. Viagem visível do setor ao destino

| Fase | O que o jogador vê |
|---|---|
| Carregamento | Esteiras alimentam o porto, braços movimentam contêineres e luzes indicam a ocupação da nave. |
| Decolagem | Compartimentos fecham, motores acendem, a sombra se afasta e os propulsores levantam poeira. |
| Saída do corpo celeste | A câmera recua do setor para a superfície e a órbita. Nuvens e efeitos atmosféricos aparecem apenas onde houver atmosfera. |
| Cruzeiro | O cargueiro percorre uma trajetória curva até a posição prevista do destino. Rastros e luzes indicam movimento. |
| Aproximação | A nave desacelera, entra em órbita e segue para a plataforma ou estação. |
| Pouso e entrega | O trem de pouso se abre, os motores reduzem e o porto descarrega os itens. |

O botão **Acompanhar nave** permite seguir a viagem ou voltar à administração sem interrompê-la. Ao tocar numa nave, mostrar proprietário, carga, origem, destino e previsão de chegada. A posição visual deve acompanhar a viagem registrada e continuar correta após reabrir o jogo.

No Android, usar modelos detalhados perto da câmera, versões simples à distância e pontos luminosos na visão geral. Permitir reduzir partículas, rastros e movimento de câmera. Testar limites em aparelhos reais antes de fixar quantidades. Como evolução visual, considerar comboios, atracação em estações, saltos interestelares e luzes noturnas proporcionais ao desenvolvimento das colônias.

## 8. Amigos no universo do jogador

Começar pelo convite na lista de amigos com o proprietário online e todos no mesmo setor. Mostrar universo, destino e permissões antes de aceitar. Usar o chat e a voz já previstos no sistema social. O proprietário pode revogar o acesso.

| Papel sugerido | Permissões iniciais |
|---|---|
| Visitante | Observar áreas autorizadas e conversar |
| Colaborador | Minerar e construir nos setores autorizados |
| Governador | Administrar setores e rotas de um corpo delegado |
| Administrador | Coordenar vários corpos dentro dos limites concedidos |

Reservar ao proprietário a exclusão do universo. Exigir autorização específica para retirar recursos, desmontar estruturas existentes ou transferir itens entre campanhas. Visitas não concederiam descobertas na campanha pessoal. Manter o inventário do visitante separado e registrar transferências autorizadas.

Tratar como etapas futuras a presença simultânea em setores diferentes, o comércio entre universos, contratos de fornecimento, megaconstruções cooperativas e universos persistentes sem o proprietário conectado. Cada uma exige definir quem valida e salva as mudanças, inclusive em desconexões e conflitos de sincronização.

## 9. Decisões pendentes por ordem de impacto

| Pergunta | Recomendação inicial |
|---|---|
| Qual setor é a capital em campanhas antigas ou com vários pontos de entrada? | Usar o setor inicial definido pelo corpo e prever recuperação se ele estiver inacessível. |
| Onde instalar a central maior e quantas centrais permitir? | Uma por campanha em Quatia e uma local por corpo colonizado. Validar tamanhos, energia e níveis em protótipo. |
| O que depende das centrais? | Manter exploração e gestão presencial livres. Vincular comandos remotos às centrais. |
| Quais operações usam o saldo global? | Construção local pode completar custos. Fábricas e exportações usam estoque físico. Definir como depositar e retirar do global. |
| Qual destino ocupa o nível 2? | Uma lua de Quatia, preservando o acesso atual a Gier. |
| Todo destino exige recurso exclusivo? | Testar em uma lua antes de estabelecer a regra para os 100 níveis. |
| Como ocorre o transporte? | Cargueiros fabricados, viagens com duração e retorno. Balancear combustível, líquidos e manutenção após o primeiro teste. |
| O que acontece enquanto o jogo está fechado? | Comparar o resultado online e offline. Decidir se o limite de produção também limita o tempo de viagem. |
| Até onde vai a cooperação inicial? | Proprietário online, convite revogável e um setor compartilhado. Definir limite de participantes após testes. |

## 10. Primeira versão recomendada

1. Exibir os setores de Quatia na central local e verificar se os totais coincidem com os estoques dos setores.
2. Adicionar uma lua com dois setores, testar o desbloqueio e carregar uma campanha antiga sem perder descobertas.
3. Conectar as duas centrais e transportar uma carga entre Quatia e a lua, respeitando a reserva mínima.
4. Acompanhar a viagem da decolagem à entrega. Fechar o jogo em trânsito e conferir que a carga chega uma única vez.
5. Convidar um amigo como visitante, alterar suas permissões e revogá-las. Confirmar que a campanha pessoal dele permanece intacta.
6. Medir desempenho no Android e revisar o equilíbrio da economia antes de expandir o catálogo de destinos.

## 11. Primeira implementação e roteiro de teste

### Prévia temporária no Android

No APK de depuração, toque em **Prévia do universo** no canto superior direito do menu principal. A inspeção começa em Aureon (nível 10). Em **Astros**, inspecione a estrela do sistema selecionado, Quatia ou Gier. Os controles de viagem voltam ao destino numerado. Os planetas usam relevo e materiais por bioma, os asteroides têm silhuetas irregulares e Gargantua exibe um disco de acreção. As 57 luas têm crateras em relevo e contornos que variam conforme o tamanho. Arraste para girar a câmera, toque nas setas para mudar de nível ou use **Destinos** para escolher um dos 100 corpos por sistema. **Decolagem**, **Órbita** e **Pouso** saltam para a etapa escolhida do percurso de 19 segundos. **Pausar** congela a reprodução, **Continuar** retoma e **Repetir** reinicia. **Inspecionar** volta à vista aproximada e **Voltar** fecha a prévia.

Os cenários de superfície são ilustrativos. A prévia reutiliza as centrais, os efeitos da cápsula, o som de lançamento e os modelos orbitais do jogo. Exibe a lua mesmo bloqueada, sem gravar uma descoberta, criar uma remessa ou entrar na campanha. A opção fica desativada em versões de distribuição.

### Validação pela campanha

As escolhas de tamanho, custo e duração abaixo são parâmetros iniciais de teste.

1. Concluir a evolução da plataforma avançada para o nível 2. Lúmen aparece no sistema de Quatia. Uma campanha antiga também pode fazer a descoberta carregando o setor que contém a plataforma evoluída. Gier, Krios-0 e Gargantua conservam os requisitos anteriores.
2. Pousar em Lúmen. A lua usa a malha orbital do jogo com dois setores liberados, 0 e 1, terreno de pedra, gelo, areia e crateras. Os minérios são do catálogo existente.
3. Na campanha local, construir o **Comando Planetário** 5×5 no setor inicial de Quatia e no de Lúmen. Krios-0 também aceita essa central. Para conectar os mundos, construir o **Comando Interplanetário** 7×7 no setor inicial de Quatia. Salvar antes de mudar de setor.
4. Tocar na central para ver estoques, conexão e estatísticas. Na linha de outro setor conectado, **Enviar** transfere do setor aberto para a linha escolhida. **Receber** faz o caminho inverso. Informar a quantidade e a reserva que deve permanecer na origem, depois tocar no material.
5. A primeira versão admite uma carga por setor de origem, até 1.000 itens por viagem. O limite efetivo considera o excedente sobre a reserva e o espaço disponível. Viagens locais levam 15 segundos e interplanetárias levam 45 segundos. O saldo pessoal global não entra na transferência.
6. Reabrir a central e tocar em **Acompanhar** para observar uma viagem dentro do mesmo sistema. Conferir a trilha no mapa e a cápsula no setor ativo. A partida e o pouso reutilizam o som da plataforma. A entrega é processada com a campanha local em execução. Se o destino ficar cheio, a carga aguarda espaço. A viagem permanece no registro do setor de origem.
7. Em uma campanha hospedada com sala EOS ativa, abrir a conversa com um amigo de identidade vinculada e usar **Convidar**. O anfitrião confirma o envio do código por mensagem privada. Em **Pausa → Visitantes**, habilitar o filtro e marcar quem pode realizar ações de gestão. O filtro é opcional e cobre as ações verificadas pela administração do servidor. Movimentação e mineração continuam disponíveis. Não há isolamento completo de visitante.

### Limites da primeira versão

- A administração e as remessas funcionam na campanha local. As viagens usam o relógio real e são verificadas ao retomar a partida. Falta integrar operações comerciais entre jogadores e simulação simultânea de setores.
- O acompanhamento entre sistemas distintos usa a contagem de tempo. Ainda faltam transição contínua da superfície à órbita, cargueiros fabricáveis, combustível, filas, rotas automáticas e atracação em estações.
- O convite usa uma sala existente e entrada por código. Permissões detalhadas, validação com duas contas EOS e persistência de um universo com o proprietário ausente continuam pendentes.
- O [catálogo provisório de níveis 4 a 100](ATLAS_DESTINOS.md) já permite validar aparência, acesso e terrenos. A economia de itens exclusivos, os desafios especiais e o balanceamento das centrais continuam pendentes.

Testes automatizados em [ColonyNetworkTest](../tests/src/test/java/ColonyNetworkTest.java), [FreightTripTest](../tests/src/test/java/FreightTripTest.java) e [KriosAccessTest](../tests/src/test/java/KriosAccessTest.java). Para validação manual, comparar a soma de estoque e carga antes e depois de uma viagem com reinício, verificar o áudio e a câmera e observar a revogação da permissão de construção em uma sessão com dois jogadores.

### Atualização de 25/12/2026 — envio de recursos pelas plataformas

- **Terminal intersetorial** (`intersector-terminal`, 3×3, 100 itens, aceita vários tipos) e **Matriz de exportação** (`export-matrix`, 4×4, 150 itens, um tipo, consome óleo) entraram no catálogo ao lado da Expedição avançada. As três podem escolher destino em qualquer corpo celeste descoberto (exceto Gier), com ou sem base.
- A carga é escolhida no próprio bloco (`LaunchCargoDialog`): recurso e quantidade saem do **núcleo do setor**, até `itemCapacity`; a plataforma lança com a quantidade escolhida em vez de exigir o buffer cheio. Pads de item único mantêm só o primeiro recurso.
- Setor sem base guarda a carga em `SectorInfo.items` (mostrada como "Carga guardada" no painel do setor) e a transfere para o núcleo no primeiro pouso (`SectorInfo.deliverWaitingCargo`, chamado em `Logic.play`).
- O payload de carga escolhida é entregue direto ao destino (`manual` em `LaunchPayloadComp`) sem alimentar a taxa abstrata de exportação; o fluxo antigo (buffer cheio) continua igual.
- `PlanetDialog.showSelect(..., true)` para todas as pads de transporte; `canSelect` no modo `select` aceita setor sem base aberto.
