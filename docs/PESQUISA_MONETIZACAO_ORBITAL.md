# Orbital • venda de recursos e conteúdo
15 de dezembro de 2026 · Estudo de produto · Propostas para Android, sem alteração nas regras do jogo

## Decisão recomendada

Se o download for gratuito, lançar primeiro uma coleção visual e um pacote de apoio. Testar recursos consumíveis em campanha solo apenas depois de medir a mineração. Para quem quer vender uma experiência completa, a alternativa mais próxima do gênero é uma campanha paga com um primeiro planeta gratuito.

## Comparação de 12 jogos

Amostra intencional de jogos com atividade registrada na Steam já em 2020, média acima de 5 mil simultâneos e pico acima de 10 mil em novembro de 2026. Inclui acesso antecipado, inclusive em Satisfactory. Os nomes levam às séries do Steam Charts. As três médias mensais estão arredondadas. O pico é o maior valor observado em novembro. As duas wikis de itens são fontes secundárias.

| Jogo | Set | Out | Nov | Pico nov | Oferta documentada | Funcionamento e aplicação sugerida |
|---|---:|---:|---:|---:|---|---|
| [Dota 2](https://steamcharts.com/app/570) | 571.294 | 648.200 | 552.096 | 887.080 | [Dota Plus](https://www.dota2.com/plus) | Assinatura com missões e fragmentos para recompensas. Separar pontos de personalização do minério usado em partidas. |
| [Apex Legends](https://steamcharts.com/app/1172470) | 115.147 | 97.171 | 103.951 | 263.888 | [FAQ da EA](https://www.ea.com/en-gb/games/apex-legends/about/frequently-asked-questions) | Moedas e materiais para cosméticos. No Orbital, começar com preço direto em reais para evitar saldo residual. |
| [Rust](https://steamcharts.com/app/252490) | 81.168 | 84.544 | 78.821 | 156.861 | [Loja de itens](https://store.steampowered.com/itemstore/252490/browse/) | Vende aparências para construção. Aplicar um tema a uma família inteira de blocos, mantendo legíveis nível e direção. |
| [Warframe](https://steamcharts.com/app/230410) | 54.756 | 60.730 | 54.958 | 86.156 | [Resource Booster](https://wiki.warframe.com/w/Resource_Booster) | Dobra recursos coletados elegíveis. Em uma fábrica automatizada o benefício escala com a base. Limitar unidades e excluir produção passiva. |
| [Path of Exile](https://steamcharts.com/app/238960) | 8.251 | 4.373 | 35.213 | 151.348 | [Currency Stash Tab](https://poedb.tw/us/Currency_Stash_Tab) | Aba especializada para moedas. Adaptar para perfis de organização, sem reduzir o espaço gratuito. |
| [Don't Starve Together](https://steamcharts.com/app/322330) | 24.183 | 27.197 | 26.262 | 69.103 | [Pacotes](https://store.steampowered.com/dlc/322330/Dont_Starve_Together/) | Combina personagem e aparências em kits. Aproveitar o formato de coleção sem colocar habilidades exclusivas à venda. |
| [Factorio](https://steamcharts.com/app/427520) | 15.580 | 15.041 | 15.155 | 27.398 | [Space Age](https://www.factorio.com/blog/post/fff-418) | Expansão anunciada a US$ 35, preço do jogo base na época. Vender novos problemas de logística em planetas opcionais. |
| [Satisfactory](https://steamcharts.com/app/526870) | 13.132 | 16.055 | 14.459 | 27.552 | [Jogo base](https://store.steampowered.com/app/526870/Satisfactory/) | Compra do jogo de automação. Referência para cobrar pelo acesso à campanha completa após um setor de demonstração. |
| [Monster Hunter World](https://steamcharts.com/app/582010) | 14.361 | 13.604 | 9.310 | 21.611 | [Iceborne](https://store.steampowered.com/app/1118010/Monster_Hunter_World_Iceborne/) | Expansão dependente do jogo base. Planejar compatibilidade de partidas entre donos de conteúdos diferentes. |
| [The Elder Scrolls Online](https://steamcharts.com/app/306130) | 7.368 | 7.707 | 7.598 | 12.403 | [ESO Plus](https://account.elderscrollsonline.com/en-us/store/product/eso_plus) | Assinatura inclui 1.650 Crowns mensais e bolsa de materiais. Após expirar, permite retirar sem novos depósitos. Nunca reter o estoque do jogador. |
| [Albion Online](https://steamcharts.com/app/761890) | 7.536 | 6.801 | 5.940 | 10.070 | [Premium](https://albiononline.com/shop/subscriptions) | Assinatura com +50% de rendimento de coleta. A cada 1.000 unidades elegíveis seriam 500 extras. Evitar essa diferença em competição. |
| [Deep Rock Galactic](https://steamcharts.com/app/548430) | 4.529 | 5.365 | 5.268 | 11.430 | [Supporter Upgrade](https://store.steampowered.com/app/801860/Deep_Rock_Galactic__Supporter_Upgrade) | Pacote de apoio cosmético. Combinar emblema, tema de núcleo e efeito de pouso sem alterar atributos. |

A média de Factorio oscilou entre 15,0 e 15,6 mil. Já a de Path of Exile multiplicou por oito de outubro para novembro. Usar somente o pico de novembro exageraria a demanda habitual do segundo. A amostra seleciona sobreviventes, mede apenas Steam e não informa usuários únicos, receita, conversão ou causa da longevidade. Para estimar vendas no Android, usar dados do próprio Orbital.

Como referência móvel separada, [Clash of Clans](https://support.supercell.com/clash-of-clans/en/articles/magic-items-and-the-trader.html) oferece itens que enchem estoques ou aceleram melhorias. Encher o estoque inteiro faz o valor da compra crescer com a capacidade. No Orbital, uma quantidade explícita é mais previsível. Não atribuí simultâneos ao título móvel.

## Quanto vale o cobre no Orbital

[CampaignConstruction](../core/src/orbital/game/CampaignConstruction.java#L33) percorre os blocos elegíveis e desbloqueia cada um cujo custo esteja coberto. O teste não consome o saldo. [GlobalInventory](../core/src/orbital/game/GlobalInventory.java#L57) exclui a reserva global quando a rede está ativa. Materiais já incorporados ao núcleo e desbloqueios persistentes exigem testes separados.

Com multiplicador 1, [uma esteira custa 1 cobre](../core/src/orbital/content/Blocks.java#L1835) e [uma perfuratriz mecânica custa 12](../core/src/orbital/content/Blocks.java#L2629). Um kit de 120 cobres equivale a dez perfuratrizes ou a seis perfuratrizes e 48 esteiras. Isso pode antecipar uma linha de produção inteira. O impacto varia conforme os outros ingredientes disponíveis.

## Catálogo experimental brasileiro

Preços hipotéticos para testar disposição a pagar. Nenhum corresponde a uma conversão dos preços estrangeiros.

| Oferta | Preço sugerido | Entrega e frequência |
|---|---:|---|
| Tema Industrial | R$ 6,90 | Aparências permanentes de esteiras e perfuratrizes, com prévia |
| Fundador Orbital | R$ 19,90 | Núcleo, pouso e emblema exclusivos do pacote, compra única, sem sobreposição com o tema |
| Suprimento de cobre | R$ 4,90 | Protótipo de 120 unidades, uma vez por conta, condicionado ao teste abaixo |
| Expedição | R$ 24,90 | Planeta opcional com setores e desafios próprios, compra única quando houver conteúdo pronto |

### Teste de venda direta

1. Medir cobre por minuto ativo após a primeira linha funcional, por estágio de campanha. Excluir estoque inicial, transferências, bônus e períodos ausentes. Usar a mediana das taxas individuais.
2. Começar simulando cinco minutos de produção. A 24 unidades/min seriam 120. A 60/min o mesmo kit poupa dois minutos. Se não houver valor percebido, retirar a oferta. Manter a velocidade gratuita.
3. Exigir que o jogador já tenha produzido o material. Simular os desbloqueios com o saldo após a entrega. Bloquear a oferta se antecipar uma construção bloqueada ou exceder o espaço disponível. Revalidar ao resgatar e preservar o crédito se faltar espaço.
4. Testar primeiro com créditos gratuitos em campanha solo isolada. Excluir mapas competitivos, placares, transferências e campanhas que possam levar o benefício para uma sala online. Se não houver isolamento confiável, manter somente a loja visual.
5. Alternativa independente para comparação — bônus de 20% sobre cobre extraído em 25 minutos ativos, limitado a 120 extras. A 24/min entrega 120, a 12/min entrega 60. Mostrar progresso e pausar fora da partida. Evitar combinar com o kit no mesmo experimento.

### Compras e restauração

Separar direitos permanentes e consumíveis do arquivo de campanha. Seguir as [orientações de verificação do Google Play](https://developer.android.com/google/play/billing/security) e o [fluxo de compra](https://developer.android.com/google/play/billing/integrate). Validar no servidor, entregar apenas compras concluídas e registrar cada token uma única vez antes de confirmar ou consumir. Manter o registro mesmo após consumo.

[CampaignSync](../android/src/orbital/android/CampaignSync.java) trata versões conflitantes. Restaurar uma cópia anterior pode apagar uma entrega local já registrada. Vincular cada resgate a uma revisão da campanha e reconciliar a versão escolhida com um histórico de entregas no servidor. Antes de cobrar, testar reinstalação, dois aparelhos, falha entre pagamento e entrega, estorno e restauração antes e depois do gasto. Se não for possível distinguir saldo gasto de entrega perdida, adiar consumíveis.

## Como validar o negócio

Comparar grupos aleatórios por conta com a mesma produção gratuita. Primeiro avaliar a loja visual. Depois comparar loja visual sozinha e com kit. Medir por 30 dias, incluindo retenção no dia 7 e no dia 30, tempo até a primeira fábrica, setores concluídos, receita bruta por conta elegível, reembolsos e reclamações. Definir amostra e tolerância de queda de retenção antes do teste com base na linha de base. Interromper diante de entrega duplicada, perda de compra ou vantagem online.

Exemplo aritmético com 10 mil contas elegíveis no mês e uma compra por pagante. A 1% de conversão, o kit de R$ 4,90 rende R$ 490 brutos. O pacote de R$ 19,90 precisa de 25 vendas para superar esse total, ou 0,25% das contas. Comparar a receita total dos grupos porque uma oferta pode substituir outra. Os valores excluem taxas, impostos, estornos e custos de produção. Não são previsão de receita.
