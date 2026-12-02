# Orbital v1.4.1 — Android (controle de unidade, Google Play Games e preparação EOS)

Release **v1.4.1** focada no Android. `versionName` **1.4.1** / `versionCode` **141**. A revisão 1.4.1 mantém o mesmo conteúdo da 1.4 e corrige a compatibilidade de dispositivos/restauração de ABIs.

> Os artefatos desta versão foram arquivados em `deploy/android/_archive/`. Use a 1.4.5 para publicar.

**Sistema operacional:** Android 7.0 (API 24) ou superior. O HUD compacto continua fixo em retrato; Battle Royale 8x8 permanece horizontal.

### Android

**Download:** `Orbital-1.4.1-android-debug.apk` (~156 MB)
`SHA-256: 8c3ea7a24c1c86ae4575d2d34aa469748e12635fe2a37ced690278c59afb3551`

1. Baixe o APK e confira a integridade com o `.sha256`.
2. Libere *instalar de fontes desconhecidas*.
3. Instale e abra; o pacote é `com.orbital.peterson.debug` e convive com a versão release.

**AAB para publicação:** `Orbital-1.4.1-unsigned.aab` (~115 MB)
`SHA-256: 0b05444bfb9874b514868df8560b06f9626439e1f1f137595a1f13edf0b71377`

O AAB é gerado **sem assinatura** (`jarsigner -verify`: `jar is unsigned`) para ser assinado com a keystore de release antes do upload. O `mapping-1.4.1.txt` correspondente acompanha o bundle.

---

### Novidades incluídas nesta build

- **Controle de unidade reformulado**: o botão **Mover** agora fica marcado enquanto espera o destino; ao receber a ordem aparece o aviso **“Clicar no destino”** no topo e o botão permanece visível (desmarcado) para uma nova ordem. Durante a escolha é possível usar zoom, pinça/gesto ou scroll do mouse sem cancelar a ação. O destino ajusta para o centro de **construções e minérios**; terreno vazio mantém o ponto exato. O botão também passou a existir no desktop, com clique esquerdo.
- **Zoom por roda do mouse no Android**: o backend Android do Arc entrega a roda vertical no eixo X do evento de scroll (`KeyCode.scroll` lê o Y, que fica em zero). Um processador de input prioritário lê esse valor e chama `renderer.scaleCamera()`, ignorando foco obsoleto do HUD e cedendo apenas para diálogos visíveis.
- **Tela de evolução de módulos sem sobreposição**: nomes longos de atributos e valores não colidem mais; cartões de munição e mineral mantêm cada leitura em uma linha; ganhos verdes são somados ao valor atual e mostram o próximo ganho; capacidades pequenas arredondam corretamente (10 → 11 no nível 2).
- **Google Play Games v2**: App ID `774194875196`; `service.init()` passou a ser chamado no Android (antes só no desktop), registrando eventos de conquistas; fila de conquistas pré-autenticação; botões **Trophies** e **Ranking** no menu principal e no menu in-game, abrindo as overlays nativas pelo fluxo de resultado de atividade do Arc; diálogo **Ferramentas → Ver SHA-1 do certificado** na ferramenta AAB Publisher.
- **Conquista “First Online Win”** (`winOnline`): dispara na primeira vitória em partida **online** — PvP de rede ou Battle Royale de 8 humanos. O showcase local (1 jogador + bots) não conta. ID GPGS mapeado: `CgkIvJbxjMQWEAIQAQ`.
- **Ponte de identidade Play Games → EOS preparada**: `EosIdentityBridge` recebe o auth code do GPGS (escopo `OPEN_ID`), envia a um backend configurável que devolve o ID token, e chama `EOS_Connect_Login` com `EOS_ECT_GOOGLE_ID_TOKEN`. As credenciais ficam em resources vazios — enquanto não forem preenchidas, a ponte é inerte e nada muda no multiplayer. **Lobbies/matchmaking e P2P/relay do EOS ainda não são usados**: o multiplayer online continua cliente-servidor por TCP.
- **Workflow de release**: o job `Release AAB to Google Play` agora imprime e resume o **SHA-1 do certificado de assinatura** (upload key), com aviso sobre Play App Signing.
- **Compatibilidade restaurada**: o app volta a incluir todos os ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`). O bridge EOS compila como no-op nos ABIs de 32 bits, sem SDK disponível — os dispositivos voltam a ser compatíveis e o jogo usa o caminho normal de multiplayer.
- **Limpeza de builds**: `docs/LIMPEZA_BUILDS.md` documenta a remoção de diretórios `build/` acumulados e o uso de `--no-daemon`.

### Verificação desta build

- Suíte completa: **834 testes, 5 falhas preexistentes** de leitura de saves `.msav` antigos e blocos removidos; nenhuma falha nova.
- `:android:assembleDebug` e `:android:bundleRelease` concluídos; `--no-daemon`.
- AAB conferido como **sem assinatura**, contendo `play-services-games-v2.properties` e as classes `com/google/android/gms/games` — a tarefa “Adicione o SDK” do Play Console deve ser marcada após o upload.
- APK debug instalado no aparelho por `adb install -r` e inicializado normalmente.
- Ferramenta AAB Publisher: **40 testes, todos OK**; extração de SHA-1/SHA-256 validada contra `keytool`.

### Pendente para publicar (fora do código)

- Assinar o AAB com a keystore de release e cadastrar o SHA-1 correspondente em *Play Games Services → Configuration → Credentials*.
- Publicar o projeto de Play Games e a conquista em *Setup and management → Publishing*.
- Adicionar a conta de tester tanto no projeto de Play Games quanto no track interno do app; testar pelo Google Play (o APK `.debug` instalado por `adb` não autentica no GPGS).
- Preencher Epic Dev Portal / OAuth Web / URL de troca de token para ativar a ponte EOS — os valores ficam em `local.properties` (gitignored) e o serviço só liga com `orbital.service.eos=true`.

> ⚠️ Build em desenvolvimento: ainda pode conter bugs. Reporte em
> <https://github.com/petersonlego98/Orbital/issues>
