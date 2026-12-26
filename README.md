# Orbital

**Uma nova experiência de automação e exploração espacial.**

[![Licença: GPLv3](https://img.shields.io/badge/licen%C3%A7a-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0.html)
[![Java](https://img.shields.io/badge/Java-17%2B-orange.svg)](https://openjdk.org/)

Orbital é um **fork independente do Mindustry**, focado em construir colônias
industriais em planetas, personalizar naves com módulos e participar de
expedições de combate e mineração em tempo real.

O projeto preserva a base de automação, construção, mapas, mods e multiplayer
herdada do Mindustry, mas desenvolve uma identidade e uma experiência próprias.

> **Estado atual:** protótipo jogável em desenvolvimento. A versão publicada
> mais recente é a **v2.2.0** para Windows e Android (`versionCode` 220) — veja
> [docs/RELEASE_NOTES_v2.2.0.md](docs/RELEASE_NOTES_v2.2.0.md). Mecânicas,
> conteúdo e balanceamento podem mudar sem aviso, e a build **pode conter bugs**.

---

## Versões instaláveis

Ambas as plataformas são geradas a partir do mesmo código-fonte e estão na
**v2.2.0**: Windows (`Orbital-2.2.0-win64-usuario.zip`) e Android
(`versionName` 2.2.0 / `versionCode` 220). Notas completas em
[docs/RELEASE_NOTES_v2.2.0.md](docs/RELEASE_NOTES_v2.2.0.md).

### Windows — `Orbital-2.2.0-win64-usuario.zip`

O release **[v2.2.0](https://github.com/petersonlego98/Orbital/releases/tag/v2.2.0)**
distribui `Orbital-2.2.0-win64-usuario.zip` com o instalador por usuário, que
**não exige permissão de administrador**, e o JRE 21 embutido.

1. Baixe o zip e confira a integridade com o arquivo `.sha256`.
2. Extraia mantendo `OrbitalSetup.exe` e a pasta `payload/` **juntos**.
3. Execute `OrbitalSetup.exe`.

> ⚠️ **Esta versão pode conter bugs.**

A instalação vai para `%LOCALAPPDATA%\Programs\Orbital`, cria o atalho na Área
de Trabalho e registra o desinstalador em *Aplicativos e recursos*. O
`Uninstall.exe` também funciona com duplo clique. Detalhes, limitações e
validação em [docs/INSTALADOR_SEM_ADMIN.md](docs/INSTALADOR_SEM_ADMIN.md).
No Windows nativo, os serviços exclusivos do Android (Google Play Games,
CloudSync autenticado, EOS/lobbies/chat/voz, notificações e compartilhamento de
texto) continuam indisponíveis; veja
[docs/PARIDADE_WINDOWS_ANDROID.md](docs/PARIDADE_WINDOWS_ANDROID.md).

### Android — `com.orbital.peterson` (`versionName` 2.2.0, `versionCode` 220)

O APK é gerado pelo módulo `android`. Notas da release:
[docs/RELEASE_NOTES_v2.2.0.md](docs/RELEASE_NOTES_v2.2.0.md).

```powershell
.\gradlew.bat :android:assembleDebug -PorbitalServicesOff=true
# saída: android\build\outputs\apk\debug\android-debug.apk
adb install -r "android\build\outputs\apk\debug\android-debug.apk"
```

Use `-PorbitalServicesOff=true` para artefatos públicos sem URLs, IDs ou
segredo de cliente dos serviços externos; sem a flag, os flags de
`local.properties` ligam Cloudflare, Supabase e EOS.

Os testes em aparelho são feitos nos dois alvos `adb`: o aparelho por **USB** e o
aparelho por **Wi-Fi** em `192.168.4.8:5556` (`adb connect 192.168.4.8:5556`). Comandos em
[docs/ARTEFATOS_ANDROID.md](docs/ARTEFATOS_ANDROID.md#teste-em-aparelho-obrigatório-nos-dois-alvos).

O APK de depuração instala como `com.orbital.peterson.debug`; o de release usa
`com.orbital.peterson` (`orbital.android` é apenas o namespace Java). Em ARM, a
tela fica em retrato por padrão e muda para paisagem apenas na Batalha Real; a
interface móvel usa escala automática por DPI, ajustável em *Settings → Graphics
→ UI Scaling*. Sem keystore configurado, o build de release gera um
AAB/APK **sem assinatura**, para ser assinado antes da publicação. O SDK EOS é
opcional e não é versionado; veja
[docs/PROVISIONAMENTO_EOS_SDK.md](docs/PROVISIONAMENTO_EOS_SDK.md).

> **Serviços externos desativados por padrão:** Cloudflare, Supabase e Epic Online Services
> só ligam com os flags `orbital.service.cloudflare`, `orbital.service.supabase` e
> `orbital.service.eos` em `local.properties` (gitignored). Sem eles, o jogo roda sem
> requisições a esses serviços e o multiplayer usa TCP/LAN. O Play Games continua ativo para
> conquistas e para o save do modo Novidades. Veja
> [docs/PLAY_GAMES_CLOUD_SAVE.md](docs/PLAY_GAMES_CLOUD_SAVE.md) e
> [docs/PARIDADE_WINDOWS_ANDROID.md](docs/PARIDADE_WINDOWS_ANDROID.md).

> Em dispositivos Android **x86/x64** (Chromebook, handhelds x86, emulador), o APK
> detecta a ABI na inicialização e ativa automaticamente o **layout desktop** já
> implementado no `core/`: paisagem, mouse/teclado e escala de interface 100%. Em
> ARM, o layout touch/retrato continua sendo o padrão. Não há build Windows
> embutido — as duas plataformas compartilham o mesmo código de interface.

---

## Requisitos de sistema (sistemas operacionais compatíveis)

| Plataforma | Sistema operacional | Observações |
|---|---|---|
| **Windows** | Windows 10 ou 11, **64 bits (x64)** | O release embute o JRE 21, então **não precisa de Java instalado**. Requer o Universal CRT, presente nesses sistemas. |
| **Android** | Android 7.0 (API 24) ou superior | `minSdkVersion 24` com `targetSdkVersion 36`. |
| **Compilação** | Windows, Linux ou macOS com **JDK 17+** | Gradle Wrapper incluído; precisa de internet na primeira compilação. |

Detalhes do Android por ABI: o APK traz bibliotecas nativas para `arm64-v8a`,
`armeabi-v7a`, `x86_64` e `x86`, e exige OpenGL ES 2.0. Em celulares, o
`arm64-v8a` é o usado; `x86_64` serve para o emulador do Android Studio.

---

## Sobre o jogo

O jogador assume o papel de comandante de uma pequena presença espacial. A
experiência alterna entre duas escalas:

- **Estratégica:** mapa estelar, planetas, setores, produção e expansão.
- **Tática:** expedições em estrelas vermelhas, com nave pilotada, combate,
  mineração de asteroides e retorno de recursos.

A produção planetária abastece a frota; as expedições trazem recursos para o
inventário global e para a expansão das colônias.

## Principais funcionalidades

- **Mapa estelar próprio**, com o sistema inicial de Orbital e o planeta
  **Quatia** como primeira colônia jogável.
- **Expedições em tempo real**, com prazo que continua correndo mesmo com o
  jogo fechado.
- **Inventário global**, que conecta os recursos obtidos nas expedições ao
  progresso planetário.
- **Torres dorsais modulares** em unidades aéreas: encaixes com orçamento,
  slots e limite de cobertura. A primeira demonstração usa a torre **Duo** nas
  unidades **Mono** e **Flare**.
- **Identidade visual própria** no tema espacial: tela de carregamento, menu e
  ícone do aplicativo com o emblema orbital da key-art.
- **Ambiente de teste de módulos**, um mapa isolado para escolher uma fuselagem
  aérea, montar módulos dorsais e defender o núcleo contra ondas aéreas, sem
  criar um save de campanha.
- **Minérios com reserva finita e raridade.** Depósitos comuns, raros e
  legendários esgotam por tile; a perfuratriz mostra o saldo restante e muda de
  alvo quando o minério acaba. Há os minérios novos `fissile-matter` e
  `dormant-cyst` e o minério universal `petrônio`.
- **Pedidos de mineração por alvo.** Toda casca controlável recebe o comando de
  mina; o diálogo de ordens escolhe um mineral específico ou "todos", e funciona
  no tablet de comando (x86) e na faixa compacta do Android.
- **Níveis de módulo e fábrica aérea evolutiva.** O catálogo de módulos traz
  filtro de pesquisa T1–T5, e a fábrica aérea sobe de nível crescendo para
  variantes ocultas de 5×5, 7×7 e 9×9. O aviso no topo do HUD lista as
  melhorias que o núcleo consegue pagar na hora.
- **Preferência de layout de interface.** Em Configurações → Gráficos
  Avançados, a opção de layout fica Automático (detecção por ABI), ARM
  (toque/retrato) ou x86 (desktop/horizontal) — e comanda também a rotação da
  tela no Android; a troca exige reiniciar o jogo.
- **Base herdada do Mindustry** para automação, transporte, defesa, editor de
  mapas, mods e multiplayer.

Atualmente, **Quatia** é o setor pacífico de produção e **Gier** é a frente de
expedição ativa. As campanhas originais de **Serpulo** e **Erekir** estão
desativadas; os corpos continuam no mapa estelar como elementos visuais.

---

## Ambiente de teste de módulos

Mapa de areia isolado (160×160), **não persistente** — nada é gravado no save da
campanha. É acessado pelo botão **Novidades** no menu principal e serve para
validar módulos dorsais em combate, sem sujar o progresso.

Ao entrar, o modo abre um assistente em três etapas:

1. **Escolha da fuselagem aérea.** Qualquer unidade aérea do conteúdo pode ser
   selecionada, ignorando o estado de desbloqueio; ela substitui a Mono inicial.
2. **Instalação dos módulos.** O botão *Gerenciar torretas* abre o catálogo de
   torres dorsais por tamanho (**1x1** a **5x5**), as armas nativas do casco e os
   encaixes de suporte (**Reparo**, **Domo de Sobrecarga** e **Campo de Força**),
   respeitando orçamento dorsal, número de slots e silhueta.
3. **Início da defesa.** As ondas só são liberadas nesta etapa. A primeira chega
   após 12 segundos e as seguintes a cada 45 segundos, sempre com unidades
   aéreas de **Serpulo e Erekir**.

O núcleo recebe **todos os recursos dos dois planetas** (itens ocultos ficam de
fora), então a defesa pode ser construída sem mineração. Fora do assistente, o
painel inferior direito continua permitindo gerar unidades aéreas sem custo, e a
ferramenta de construções inimigas permite escolher o time (**Crux**, **Malis**,
**Greer** ou **Blue**) e posicionar, remover ou limpar estruturas no mapa.

---

## Origem do projeto

Orbital é um fork do [Mindustry](https://github.com/Anuken/Mindustry),
criado originalmente por **Anuken** e desenvolvido por centenas de
colaboradores da comunidade.

- O código original e os recursos originais do Mindustry são distribuídos sob a
  **GNU General Public License v3.0 (GPLv3)**.
- Orbital mantém a mesma licença para o código e para os recursos próprios, e
  preserva os créditos e avisos do projeto original.
- Efeitos sonoros, fontes e ícones mantêm licenças próprias (**MIT**,
  Creative Commons, SIL OFL e termos específicos) e não são relicenciados pela
  GPLv3. Veja `THIRD_PARTY_LICENSES/assets.txt`.
- Este fork **não é afiliado, patrocinado ou endossado por Anuken**.

Consulte [CREDITS.md](CREDITS.md) para os créditos completos.

---

## Como executar

### Requisitos

- **JDK 17 ou superior**.
- Gradle Wrapper incluído no repositório.
- Conexão com a internet na primeira compilação para baixar dependências.

### Rodar em modo de desenvolvimento

Windows:

```powershell
.\gradlew.bat :desktop:run
```

Linux/macOS:

```bash
./gradlew :desktop:run
```

### Gerar o JAR executável

Windows:

```powershell
.\gradlew.bat :desktop:dist
```

Linux/macOS:

```bash
./gradlew :desktop:dist
```

O arquivo é gerado em `desktop/build/libs/Orbital.jar`.

### Gerar o executável Windows (.exe)

O processo completo com `jpackage` e a cópia dos arquivos legais está descrito
em [docs/BUILD_EXECUTAVEL.md](docs/BUILD_EXECUTAVEL.md).

### Gerar o instalador por usuário (Windows)

```bash
bash installer/build.sh
```

O comando produz `build/installer/OrbitalSetup.exe` e
`build/installer/payload/`; os dois devem ser distribuídos juntos. Neste
ambiente o build usa MinGW-w64 `g++`/`windres` — exceção autorizada à regra do
`cl.exe`, documentada em
[docs/INSTALADOR_SEM_ADMIN.md](docs/INSTALADOR_SEM_ADMIN.md).

### Rodar os testes

```powershell
.\gradlew.bat :tests:test
```

---

## Estrutura do repositório

| Caminho | Conteúdo |
|---|---|
| `core/` | Código principal do jogo, conteúdo e assets. |
| `desktop/` | Launcher e empacotamento para desktop. |
| `server/` | Servidor dedicado. |
| `tests/` | Testes automatizados. |
| `tools/` | Ferramentas de build e geração de assets. |
| `installer/` | Fonte e script de build do instalador por usuário para Windows. |
| `annotations/` | Processadores de anotação usados na compilação. |
| `docs/` | Visão de jogo, relatórios de design e guias de build. |
| `THIRD_PARTY_LICENSES/` | Licenças de bibliotecas e recursos de terceiros. |

Os documentos de design ficam em:

- [Visão de jogo](docs/VISAO_DE_JOGO_ORBITAL.md)
- [Sistema de setores](docs/RELATORIO_SISTEMA_DE_SETORES.md)
- [Torres como módulos](docs/RELATORIO_TORRES_COMO_MODULOS.md)
- [Controles do jogador e módulos dorsais](docs/CONTROLES_JOGADOR_E_MODULOS.md)
- [Valores de construção dos módulos](docs/CATALOGO_VALORES_CONSTRUCAO_MODULOS.md)
- [Suprimento dos módulos (munição/líquido e energia)](docs/SUPRIMENTO_MODULOS.md)
- [Unidades de Orbital](docs/RELATORIO_UNIDADES_ORBITAL.md)
- [Licenciamento de assets](docs/LICENCIAMENTO_ASSETS.md)
- [Guia de compilação do executável](docs/BUILD_EXECUTAVEL.md)
- [SDK EOS no Android](docs/PROVISIONAMENTO_EOS_SDK.md)
- [Notas da build de desenvolvimento 1.4.8 (não publicada)](docs/RELEASE_NOTES_v1.4.8.md)
- [Layout vertical dos menus do HUD compacto](docs/LAYOUT_VERTICAL_MENUS.md)
- [Auditoria de licenças (novembro de 2026)](docs/auditoria-licencas-2026-11.md)
- [Auditoria de refatoração (dezembro de 2026)](docs/RELATORIO_AUDITORIA_REFATORACAO_2026-12.md)
- [Atributos por nível das construções e o menu de informação](docs/RELATORIO_ATRIBUTOS_NIVEL_CONSTRUCOES.md)
- [Substituição de assets incompatíveis por MIT](docs/SUBSTITUICAO_ASSETS_MIT.md)
- [Migração dos efeitos sonoros para MIT](docs/PROPOSTA_MIT_ASSETS.md)
- [Instalador sem administrador](docs/INSTALADOR_SEM_ADMIN.md)
- [Modo MOBA 5v5 (relatório)](docs/RELATORIO_MODO_MOBA.md)
- [Requisitos da cena MOBA 3D](docs/REQUISITOS_CENA_MOBA_3D.md)
- [Unidades terrestres 3D](docs/RELATORIO_UNIDADES_TERRESTRES_3D.md)
- [Arquitetura de movimento das unidades terrestres](docs/ARQUITETURA_MOVIMENTO_UNIDADES_TERRESTRES.md)
- [Expansão do universo e gestão das colônias](docs/EXPANSAO_DO_UNIVERSO.md)
- [Atlas de destinos da Expedição](docs/ATLAS_DESTINOS.md)
- [Notas da release v2.2.0](docs/RELEASE_NOTES_v2.2.0.md)

---

## Licença e conformidade GPLv3

Orbital é **software livre** distribuído sob a
**[GNU General Public License v3.0](LICENSE)**.

Isso significa que você pode:

- executar o jogo para qualquer finalidade;
- estudar e modificar o código-fonte;
- redistribuir cópias do jogo;
- redistribuir versões modificadas.

Desde que respeite a GPLv3, incluindo a manutenção da mesma licença, a
preservação dos avisos de copyright e a disponibilização do código-fonte
correspondente.

### Distribuição de binários

Quem redistribuir o Orbital em formato binário deve:

1. Incluir o texto completo da licença em `LICENSE` e
   `THIRD_PARTY_LICENSES/GPL-3.0.txt`.
2. Manter `CREDITS.md`, `NOTICE.txt` e a pasta `THIRD_PARTY_LICENSES/`.
3. Disponibilizar o código-fonte correspondente à versão distribuída.
4. Preservar os créditos de Anuken, da comunidade do Mindustry e dos
   colaboradores do Orbital.
5. Não impor restrições adicionais sobre os direitos concedidos pela GPLv3.

O código-fonte correspondente deste fork está disponível em:

**https://github.com/petersonlego98/Orbital**

### Bibliotecas e assets

O projeto utiliza bibliotecas de terceiros com licenças próprias, incluindo
Arc, Rhino, LWJGL, FreeType, lz4-java, Steamworks4j, JLine e o backend SDL.

Os assets também têm origens distintas:

- **Música:** as 19 faixas são próprias do Orbital, geradas com Google Lyria 3
  (prompts em `docs/LYRIA_LOOPS.md` e `docs/LYRIA_ALL_MUSIC_PROMPTS.md`), e são
  distribuídas sob GPLv3. Nenhuma faixa original do Mindustry permanece no jogo.
- **Sprites, mapas, shaders e traduções:** GPLv3.
- **Modelos 3D (`core/assets/models`):** malhas próprias geradas no Tripo 3D
  com plano pago, modelos derivados dos sprites do jogo e geometria procedural,
  distribuídos sob GPLv3.
- **Efeitos sonoros:** 166 arquivos OGG GPL-3.0-or-later de Anuken e
  colaboradores, 40 WAV originais sintetizados para o Orbital sob MIT e 1 OGG
  em domínio público (207 no total). Consulte o manifesto arquivo por arquivo.
- **Fontes:** Noto Sans JP e Fira Code (SIL OFL 1.1), Cozette e ProggyCleanTT
  (MIT) e a fonte de ícones Fontello/Bootstrap Icons.
- **Ícones:** Font Awesome, Bootstrap Icons, Entypo, Zocial, Iconic, Elusive,
  MFG Labs e ícones próprios.

Consulte:

- [THIRD_PARTY_LICENSES/libraries.txt](THIRD_PARTY_LICENSES/libraries.txt)
- [THIRD_PARTY_LICENSES/assets.txt](THIRD_PARTY_LICENSES/assets.txt)
- [THIRD_PARTY_LICENSES/fonts.txt](THIRD_PARTY_LICENSES/fonts.txt)
- [THIRD_PARTY_LICENSES/creative-commons.txt](THIRD_PARTY_LICENSES/creative-commons.txt)
- [THIRD_PARTY_LICENSES/OFL-1.1.txt](THIRD_PARTY_LICENSES/OFL-1.1.txt)
- [THIRD_PARTY_LICENSES/MIT-ProggyCleanTT.txt](THIRD_PARTY_LICENSES/MIT-ProggyCleanTT.txt)
- [THIRD_PARTY_LICENSES/MIT-Cozette.txt](THIRD_PARTY_LICENSES/MIT-Cozette.txt)
- [THIRD_PARTY_LICENSES/MIT-BootstrapIcons.txt](THIRD_PARTY_LICENSES/MIT-BootstrapIcons.txt)
- [THIRD_PARTY_LICENSES/MIT-Original-Sounds.txt](THIRD_PARTY_LICENSES/MIT-Original-Sounds.txt)
- [THIRD_PARTY_LICENSES/manifest.csv](THIRD_PARTY_LICENSES/manifest.csv)

O inventário de licenças pode ser verificado com:

```powershell
python tools/audit_assets.py --check
```

### Sem garantia

O Orbital é distribuído na esperança de que seja útil, mas **sem nenhuma
garantia**, sem sequer a garantia implícita de comercialização ou adequação a
um determinado propósito. Consulte a GPLv3 para os termos completos.

---

## Créditos

- **Mindustry original:** Anuken e colaboradores da comunidade.
- **Orbital:** equipe Orbital e colaboradores do fork.
- **Tradutores e contribuidores:** lista em `core/assets/contributors`.

Créditos detalhados: [CREDITS.md](CREDITS.md).

---

## Links

- **Repositório do Orbital:** https://github.com/petersonlego98/Orbital
- **Releases e versão instalável:** https://github.com/petersonlego98/Orbital/releases
- **Release v2.2.0 (Windows e Android):** https://github.com/petersonlego98/Orbital/releases/tag/v2.2.0
- **Release v2.1.0 (Windows e Android):** https://github.com/petersonlego98/Orbital/releases/tag/v2.1.0
- **Release v2.0.1 (Windows e Android):** https://github.com/petersonlego98/Orbital/releases/tag/v2.0.1
- **Release v1.1.0 (Windows):** https://github.com/petersonlego98/Orbital/releases/tag/v1.1.0
- **Release v1.0.0 (Windows):** https://github.com/petersonlego98/Orbital/releases/tag/v1.0.0
- **Issues:** https://github.com/petersonlego98/Orbital/issues
- **Repositório original do Mindustry:** https://github.com/Anuken/Mindustry
- **Licença GPLv3:** https://www.gnu.org/licenses/gpl-3.0.html

---

## Contribuindo

Contribuições são bem-vindas. Antes de abrir uma issue ou pull request:

1. Verifique se a proposta está alinhada com a visão de jogo em
   `docs/VISAO_DE_JOGO_ORBITAL.md`.
2. Preserve os créditos e avisos de licença existentes.
3. Mantenha o código e os assets próprios sob GPLv3 e preserve as licenças e
   atribuições dos recursos de terceiros.
4. Descreva claramente o problema ou a funcionalidade proposta.

Para bugs, abra uma [issue](https://github.com/petersonlego98/Orbital/issues)
incluindo versão, sistema operacional, passos para reproduzir e, se possível,
o log da sessão.
