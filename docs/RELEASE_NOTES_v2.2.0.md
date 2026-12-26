# Orbital v2.2.0 — Windows e Android

Release **v2.2.0** com o instalador Windows e o Android `versionName` **2.2.0** /
`versionCode` **220** (`minSdk 24`, `targetSdk 36`). Windows e Android
compartilham o mesmo `core/`.

**Sistemas operacionais:** Windows 10/11 64 bits (JRE 21 embutido, sem exigir
administrador); Android 7.0 (API 24) ou superior.

## Downloads

### Windows

**Download:** `Orbital-2.2.0-win64-usuario.zip` (174,5 MB — `OrbitalSetup.exe` + `payload/`)
`SHA-256: 2eb893490e56041a15a4cfffa44589405dd6490f0f4eb66003c44f62b8e3eb6a`

1. Baixe o zip e confira a integridade com o `.sha256`.
2. Extraia mantendo `OrbitalSetup.exe` e a pasta `payload/` **juntos**.
3. Execute `OrbitalSetup.exe`: instala em `%LOCALAPPDATA%\Programs\Orbital`, cria
   atalhos e registra o desinstalador em `HKCU` — sem UAC.

### Android

**Download (APK debug):** `Orbital-2.2.0-android-debug.apk` (176,3 MB)
`SHA-256: aa81a6354e6987cdea52fb809c57893e7dc46446d7ee2a17f5d96ed59f39c437`

O APK debug é assinado com a chave de depuração (`com.orbital.peterson.debug`) e
foi compilado sem os serviços externos opcionais (veja abaixo). Para instalar:

1. Baixe o APK e confira o `.sha256`.
2. Libere *instalar de fontes desconhecidas*.
3. Instale e abra; o pacote convive com a versão release (`com.orbital.peterson`).

## Novidades desde a v2.1.0

- **MOBA 5v5 3D — mapa e combate:** o mapa dobrou para **288×288 tiles** (base azul
  em 14,14 e vermelha em 274,274), com torres em 42%/30%/18% da rota, acampamentos e
  covis espelhados. Alcances, velocidades e tiros agora saem das armas reais do jogo
  2D (`MobaRanges`): cada unidade atira no alcance do seu projétil, torres T1/T2/T3
  cobrem 30/32,5/62,5 tiles e o projétil viaja na velocidade real. As ondas viajam em
  fila única e abrem em linha ao lutar (3 melee + 3 ranged lado a lado), aliados
  enfileiram atrás em vez de se empurrar, o desvio lateral tem lado fixo por 0,6 s e
  os projéteis agora têm direção correta (antes apontavam para a origem do mapa).
  Acampamentos e monstros deixaram de curar/resetar enquanto continuam sendo
  atingidos, então o jungler consegue limpar a selva e caçar os monstros T5.
- **MOBA 5v5 3D — animação:** pose de passada por tipo (`mech`, `legs`, `tank`,
  `crawl`, `hover`), inclinação na curva, respiro parado e poeira nos pés, com a
  intensidade do bob proporcional ao tamanho da unidade.
- **Ordens automáticas das unidades:** **ataque automático** (a unidade persegue o
  inimigo mais próximo; sem inimigo, fica armada esperando), **defesa automática**
  ampliada para cascos de cura e com arma montada, e **alerta de dano**: quando uma
  unidade ou construção aliada leva dano, os defensores vão atrás de quem atacou.
  Ataque e defesa se excluem.
- **Novas construções e logística:**
  - **Refinaria de Petrônio** (4×4): carrega como o reator de impacto e refina 10
    petrônio em cobre, chumbo, carvão, grafite, silício, titânio, tório, berílio e
    tungstênio a cada ciclo; exige escória e todos os líquidos/gases, pode ser
    construída sobre lagos de escória e, em setores de estrela, puxa hidrogênio e
    nitrogênio da própria estrela.
  - **Duto de Surge** (50 itens/s, resfriado a criofluido): aceita itens de qualquer
    lado e pode ser construído sobre escória.
  - **Carga de unidade** de volta ao catálogo: `UnitCargoLoader` e
    `UnitCargoUnloadPoint` (capacidade e velocidade de construção de drones por nível).
  - **Terminal intersetorial** (3×3, 100 itens, vários tipos) e **Matriz de
    exportação** (4×4, 150 itens, um tipo, consome óleo).
  - A centrífuga de escória saiu do modo debug.
- **Launch pads com carga escolhida:** nas três pads de transporte (Expedição
  avançada, Terminal intersetorial e Matriz de exportação) dá para escolher **o
  recurso e a quantidade** que saem do **núcleo do setor**; a pad lança com a
  quantidade escolhida em vez de exigir o buffer cheio. O destino pode ser **qualquer
  setor de qualquer corpo celeste descoberto**, com ou sem base: o setor ainda sem
  base guarda a carga ("Carga guardada" no painel) e a transfere para o núcleo no
  primeiro pouso. O payload de carga escolhida entrega direto ao destino, sem duplicar
  a exportação abstrata.
- **Estrelas jogáveis:** o sol deixou de ser só cenário — cada estrela tem um setor de
  estação sobre um mar de plasma (piso de escória, deck metálico e chaminés basálticas)
  e é clicável no mapa como os outros corpos.
- **Construção e interface:**
  - Catálogo de construções: tocar num card só seleciona; a barra de prévia mostra o
    custo e o botão **CONSTRUIR**.
  - Menu flutuante junto à prévia com **CANC / MOVER / GIRAR / CONSTRUIR**; no toque,
    tocar o chão deixa os planos pendentes e CONSTRUIR confirma; segurar MOVER arrasta
    os planos.
  - Tela de pesquisa com abas **Módulos** e **Evolução**; a evolução das construções e
    as informações das construções passaram para lá, com faixa das evoluções em
    andamento.
  - No popup do Núcleo, o botão **Melhorar** vem antes da grade de itens.
  - O painel de dicas de construção do desktop foi removido (as teclas continuam).
- **Documentação:** novo [ARQUITETURA_MOVIMENTO_UNIDADES_TERRESTRES.md](ARQUITETURA_MOVIMENTO_UNIDADES_TERRESTRES.md);
  relatório do MOBA, controles, atributos por nível e expansão do universo atualizados
  com o estado de 25/12/2026.

## Serviços por plataforma e privacidade

- O instalador Windows compartilha todo o jogo do `core/`, mas os serviços de
  plataforma que dependem do launcher Android (Google Play Games, saves em
  nuvem, CloudSync autenticado, EOS/lobbies/chat/voz, notificações, compartilhar
  texto e foco de áudio) continuam indisponíveis no Windows. Detalhes em
  [PARIDADE_WINDOWS_ANDROID.md](PARIDADE_WINDOWS_ANDROID.md).
- **APK público sem serviços externos:** o APK debug anexado foi compilado com
  `-PorbitalServicesOff=true`; não contém URLs, IDs nem o segredo de cliente do
  EOS de `local.properties`. Cloudflare, Supabase e EOS ficam desligados; o
  multiplayer usa TCP/LAN e o Play Games continua ativo para conquistas e save
  do modo Novidades.

## Verificação

- `:desktop:dist`, `jpackage` (`app-version=2.2.0`) e `installer/build.sh`:
  concluídos; payload com 374 arquivos.
- `:android:assembleDebug -PorbitalServicesOff=true`: concluído
  (`com.orbital.peterson.debug`, `versionName 2.2.0-debug`, `versionCode 220`).
- Testes afetados por esta release (57 testes em 10 classes: MOBA, ordens automáticas,
  catálogo/posicionamento, carga das launch pads): todos passaram. A suíte completa
  não foi rerodada nesta release.
- Os hashes `.sha256` dos anexos foram conferidos após a geração.

> Build em desenvolvimento: ainda pode conter bugs. Reporte em
> <https://github.com/petersonlego98/Orbital/issues>
