# Arquitetura de Servidor Online (Custo Zero) — Orbital

Documentação da arquitetura híbrida **P2P + Backend Serverless** projetada para operar o Orbital no estilo *Hades' Star / Dark Nebula* com **custo zero**, **sem exigência de CNPJ** e **sem cartão de crédito**.

> **Estado atual:** esta arquitetura descreve os serviços **quando ativados**. Nesta versão,
> Cloudflare, Supabase e Epic Online Services ficam **desligados por padrão**; o Play Games
> continua ativo. Os flags `orbital.service.*` em `local.properties` (gitignored) controlam
> cada um. Com tudo desligado, o jogo roda localmente e o multiplayer usa TCP/LAN.

---

## 1. Visão Geral

Em vez de manter uma VPS ligada 24/7 simulando partidas na nuvem (modelo caro e difícil de escalar gratuitamente), a arquitetura separa o jogo em **quatro responsabilidades integradas**:

1. **Identidade e Conquistas (Android):** **Google Play Games Services v2** (já integrado em [PlayGamesService.java](file:///d:/Projetos/Orbital/android/src/orbital/android/PlayGamesService.java)).
2. **API Gateway, Validação e Cache:** **Cloudflare** (Workers + CDN/KV).
3. **Banco de Dados Principal e Chat Social:** **Supabase** (PostgreSQL + Realtime WebSockets), podendo usar o **Cloudflare D1** como apoio/cache ou alternativa.
4. **Partidas Multiplayer em Tempo Real:** **Epic Online Services (EOS)** com P2P, Lobbies e **Relay gratuito (TURN/STUN)**.

```mermaid
flowchart LR
    subgraph Client["Cliente Orbital (Android / Desktop)"]
        GPG["Google Play Games v2\n(Auth + Conquistas)"]
        Core["Core / Vars.service\n(Save local + dirty flag)"]
        Net["NetProvider\n(EOS P2P via JNI)"]
    end

    subgraph CF["Cloudflare (Free Tier - Sem CNPJ/Cartão)"]
        Worker["Cloudflare Workers\n(API /bootstrap, /sync e Cache)"]
    end

    subgraph Supa["Supabase (Free Tier - Sem CNPJ/Cartão)"]
        PG["PostgreSQL (500 MB)\n(Contas, Estado JSON, Rankings, Alianças)"]
        RT["Supabase Realtime\n(Chat Aliança / Global via WebSocket)"]
    end

    subgraph Epic["Epic Online Services (Individual - Grátis)"]
        EOSLobby["EOS Lobbies\n(Salas P2P)"]
        EOSRelay["EOS P2P + Relay\n(NAT Traversal / 4G)"]
    end

    GPG -->|Token / Player ID| Core
    Core -->|HTTPS JSON mínimo| Worker
    Worker -->|SQL / REST| PG
    Core <-->|WebSocket sob demanda| RT
    Net <-->|Matchmaking| EOSLobby
    Net <-->|Pacotes da Partida| EOSRelay
```

---

## 2. Papel de Cada Plataforma

### 2.1 Google Play Games Services v2 (Autenticação e Conquistas)
* **Função:** Identidade oficial do jogador no Android, desbloqueio de conquistas (`Achievement`) e leaderboards.
* **Integração existente:** [PlayGamesService.java](file:///d:/Projetos/Orbital/android/src/orbital/android/PlayGamesService.java) e [AndroidLauncher.java](file:///d:/Projetos/Orbital/android/src/orbital/android/AndroidLauncher.java).
* **No fluxo online:** O ID/token do jogador autenticado no Play Games (ou UUID/Steam no Desktop) é usado para vincular a conta no backend da Cloudflare e na *Connect Interface* do EOS (sem obrigar o jogador a criar conta Epic).

### 2.2 Cloudflare (Workers + Cache/CDN)
Atua como a **porta de entrada segura** da API (e camada de cache):

* **Cloudflare Workers (API Gateway & Anti-cheat):**
  * Recebe `/bootstrap` e `/sync`, valida identidade, calcula produção de recursos offline usando o relógio do servidor (*timestamp*) e protege as chaves do banco.
  * **Não dorme / não pausa** por inatividade.
* **Cache de leituras públicas:**
  * Rankings globais, tabelas de balanceamento e notícias ficam cacheados na Cloudflare para não consumir o tráfego de saída (*egress*) do Supabase.

### 2.3 Supabase (PostgreSQL + Realtime)
Responsável pela **persistência principal** e **comunicação social**:

* **PostgreSQL (500 MB grátis):**
  * Banco relacional completo, ideal para consultas de rankings, busca de alianças/corporações e `JSONB` indexado.
* **Supabase Realtime (WebSockets):**
  * Gerencia o chat de aliança/global e presença online, **liberando os Durable Objects da Cloudflare** para não disputar o limite de 100.000 req/dia do Worker.
* **Ponto de atenção (Plano Free):**
  * O Supabase pausa o projeto se ficar **7 dias seguidos sem nenhuma requisição** (basta reativar no painel; em produção com acessos diários não pausa) e possui limite de **5 GB/mês de egress** (mitigado pelo cache da Cloudflare na frente).

### 2.4 Epic Online Services — EOS (P2P e Matchmaking)
Responsável pelas **partidas em tempo real (micro)**:

* **Lobbies:** Criação e entrada em salas P2P por ID sem expor o IP real dos jogadores (navegação/matchmaking automático não está implementado).
* **P2P + NAT Traversal + Relay Gratuito:**
  * Tenta conexão direta entre os dispositivos (STUN / Hole Punching).
  * Quando o jogador está em **4G/5G ou Wi-Fi com CGNAT** e a conexão direta falha, os **servidores Relay (TURN) da Epic** encaminham os pacotes automaticamente **sem custo e sem limite de banda**.
* **Integração técnica no Orbital:**
  * O SDK do EOS é em C/C++. Requer uma ponte **JNI** compilada com Android NDK para `.so` (`liborbital_eos.so`, ligada a `libEOSSDK.so`) e um `EosNetProvider` que implementa `NetProvider` sobre o `ArcNetProvider`; o build desktop Windows não inclui SDK/DLL da Epic.

### 2.5 Status da integração EOS (30/11/2026)

| Parte | Situação |
|---|---|
| Identidade (Play Games → EOS Connect) | **Implementada.** `PlayGamesService` pede o auth code, o Worker troca por `idToken` e `EosIdentityBridge` faz `EOS_Connect_Login` com `EOS_ECT_GOOGLE_ID_TOKEN`. |
| P2P | **Implementada.** `EosNetProvider` envia e recebe pacotes por `EOS_P2P` usando o PUID remoto como endereço (`eos:<puid>`). |
| Relay (TURN/STUN) | **Implementada.** `EOS_P2P_SetRelayControl(EOS_RC_AllowRelays)` deixa os relays da Epic liberados para quem não consegue conexão direta (4G/CGNAT). |
| Lobbies | **Implementada.** Criação/entrada por ID, leitura de membros e do dono do lobby; o dono do lobby é o endereço P2P do host. O lobby nasce no setup da **Batalha Real**, depois da escolha do número de jogadores: o lobby é dimensionado com esse número e o ID é o endereço de entrada. |
| Matchmaking / sessões / overlay | **Não implementados** (descoberta automática de salas e overlay). O lobby é por ID, sem matchmaking. A Batalha Real pode ser hospedada pelo menu com lobby EOS e P2P/relay; o comando de servidor dedicado `host-br` continua em ArcNet/TCP puro. |

**Restrição do SDK:** o EOS SDK não é thread safe. Todas as chamadas (`tick`, envio, recebimento, login) rodam na thread principal do jogo, conduzidas por `Trigger.draw` dentro de `EosNetProvider.pollFrame()`. Rodar o tick em uma thread separada derrubava o app com SIGSEGV dentro de `libEOSSDK.so`.

**Fluxo da Batalha Real com lobby (Android):**
1. Menu → *Batalha Real* → `BattleRoyalePreSetupDialog`: escolhe de 1 a 8 participantes (cada número é um participante, `squadSize = 1`) e a origem das vagas.
2. *Preencher vagas com bots* → partida local, sem lobby; as vagas vazias da contagem escolhida são ocupadas por IAs (`fillWithBots`).
3. *Esperar jogadores reais* → o app cria o lobby EOS com o tamanho escolhido, sobe o servidor da partida (`BattleRoyaleMode.startHostedMatch`) e mostra o ID do lobby.
4. *Entrar com ID do lobby* → o outro jogador entra no lobby, lê o PUID do dono e o tamanho da partida (`EosLobbies.maxMembers()`) e conecta em `eos:<puid>`; regras e mapa chegam pela sincronização do ArcNet, e o loot largado no chão é autoritativo no host e replicado aos clientes via `BattleRoyaleLoot` / `BattleRoyaleLootNet` (snapshots JSON, pedidos de pickup/drop).

---

## 3. Modelo de Dados Enxuto (D1)

Para maximizar o número de jogadores no plano gratuito (limite de **500 MB por banco D1**, até **10 bancos = 5 GB**), cada jogador ocupa **1 linha principal** com os dados compactados em JSON (~1 KB a 2 KB por conta):

| Coluna | Tipo | Descrição |
|---|---|---|
| `player_id` | `TEXT PK` | ID único (Play Games / Steam / UUID) |
| `alliance_id` | `TEXT` | ID da aliança/corporação (opcional) |
| `state_json` | `TEXT` | JSON compacto: recursos, níveis, naves, setores |
| `last_sync_at` | `INTEGER` | Timestamp UTC (segundos) da última atualização |
| `version` | `INTEGER` | Controle de concorrência otimista |

### Estratégia de Economia de Requisições
Como o gargalo do plano gratuito é o limite de **100.000 requisições/dia** do Worker e dos Durable Objects:

1. **Endpoint único de entrada (`GET /bootstrap`):**
   * Uma única requisição ao abrir o jogo retorna: estado do jogador, hora oficial do servidor e últimas mensagens da aliança.
2. **`Dirty flag` na escrita (`POST /sync`):**
   * O cliente só envia atualização ao servidor (no `pause()` do `ClientLauncher` ou após ação crítica/fim de partida P2P) **se houver alteração real**. Se o jogador apenas abriu o app para olhar o mapa e fechou, consome **0 escritas**.
3. **Cooldown de reabertura:**
   * Se o jogador minimizar e reabrir o app em menos de 5–10 minutos sem alterações pendentes, usa o cache local + cálculo determinístico de tempo, evitando repetir `GET /bootstrap`.
4. **Chat separado por contexto:**
   * **Chat dentro da partida:** trafega **100% pelo P2P do EOS** (custo **0** na Cloudflare).
   * **Chat de aliança:** carregado sob demanda ao abrir a aba (sem *pings* ou *heartbeats* constantes).
5. **Dados estáticos fora do Worker:**
   * Tabelas de balanceamento, eventos e notícias ficam em JSON estático na CDN (Cloudflare Pages / GitHub Pages), sem consumir cota do Worker.

---

## 4. Limites do Plano Gratuito e Capacidade Estimada

### Cotas Oficiais do Plano Gratuito
* **Cloudflare Workers:** 100.000 requisições/dia (reset às 00:00 UTC).
* **Supabase Free:** 500 MB de PostgreSQL, 5 GB/mês de *egress*, WebSockets Realtime inclusos (pausa após 7 dias sem uso).
* **Cloudflare D1 (opcional como apoio/cache):** 5 milhões de leituras/dia, 100.000 escritas/dia, até 500 MB por banco (5 GB total).
* **EOS P2P + Relay:** gratuito sem cota de banda para sessões P2P.

### Capacidade por Frequência de Abertura do App
Considerando um jogo estilo *Dark Nebula* (sessões curtas várias vezes ao dia) com as otimizações da Seção 3 (~2 requisições por sessão efetiva):

| Perfil do Jogador | Aberturas / dia | Req / jogador / dia | Capacidade (100k req/dia) |
|---|---|---|---|
| **Casual** | 2–3x / dia | ~6 req | **~16.000 jogadores ativos/dia** |
| **Médio (com cooldown + dirty flag)** | 6–8x / dia | ~10–14 req | **~7.000 a 10.000 jogadores ativos/dia** |
| **Hardcore (sem otimização)** | 15x / dia | ~35 req | **~2.800 jogadores ativos/dia** |

* **Contas cadastradas no D1:** ~250.000 a 500.000 contas por banco de 500 MB (até 2,5M+ usando múltiplos bancos com *sharding* por `player_id`).

---

## 5. Fallback e Desativação da Cloudflare (Sem Atualizar o APK)

> **Status:** o mecanismo abaixo está implementado no cliente e nos dois provedores.
> O guia operacional está em [CLOUD_SYNC_FALLBACK.md](CLOUD_SYNC_FALLBACK.md).

No plano **Free da Cloudflare (sem cartão)**, atingir 100.000 requisições/dia não gera cobrança — as requisições passam a ser bloqueadas até `00:00 UTC`. Para evitar que o jogo fique indisponível ou permitir trocar de provedor a qualquer momento sem publicar um novo APK, o cliente implementa um **mecanismo de failover**:

```mermaid
flowchart TD
    Start["Abrir o jogo"] --> Config["Ler config remota (JSON no GitHub Pages/Raw)"]
    Config --> CheckForce{"forceFallback == true?"}
    CheckForce -- Sim --> Fallback["Usar Fallback\n(Supabase Edge Functions)"]
    CheckForce -- Nao --> Primary["Tentar Primário\n(Cloudflare Workers)"]
    Primary --> CheckErr{"Erro 429 / 5xx / Timeout?"}
    CheckErr -- Nao --> OK["Sync concluído no PostgreSQL"]
    CheckErr -- Sim --> Fallback
    Fallback --> OK
```

### Como funciona na prática
1. **Mesmo contrato de API nos dois provedores:** Tanto o **Cloudflare Worker** quanto a **Supabase Edge Function** (500.000 invocações/mês grátis) expõem os mesmos endpoints (`/bootstrap` e `/sync`) e gravam no mesmo PostgreSQL do Supabase.
2. **Remote Config estático:** Um JSON pequeno hospedado gratuitamente (ex: GitHub Pages / Raw) define:
   ```json
   {
     "primaryUrl": "https://orbital-api.workers.dev/api",
     "fallbackUrl": "https://seu-projeto.supabase.co/functions/v1",
     "forceFallback": false
   }
   ```
3. **Duas camadas de proteção:**
   * **Desativação remota imediata:** Alterar `"forceFallback": true` (ou apontar `primaryUrl` para outro host) desativa a Cloudflare para todos os jogadores na próxima abertura do app.
   * **Failover automático em execução:** Se a Cloudflare retornar HTTP `429`, `5xx` ou timeout durante uma sessão, o cliente chaveia automaticamente para `fallbackUrl` na memória.

---

## 6. Evolução Quando Ultrapassar o Plano Gratuito

Caso o jogo ultrapasse ~10.000 jogadores ativos por dia:
1. **1º passo (US$ 5/mês):** Migrar apenas a Cloudflare para o plano *Workers Paid* (inclui milhões de requisições no Worker, D1 e Durable Objects), mantendo **EOS P2P** e **Play Games** em custo zero.
2. **2º passo (se necessário):** Adicionar *sharding* de bancos D1 ou migrar o banco para PostgreSQL dedicado caso o modelo relacional cresça.
