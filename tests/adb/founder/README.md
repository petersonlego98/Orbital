# Pacote Fundador no Android de teste

> Em PowerShell, defina `$env:ORBITAL_ADB_DEVICE` com o endereço e a porta do aparelho de teste.

Antes de compilar os testes, defina `FOUNDER_TEST_PROJECT_REF` com a referência do projeto Supabase de testes e `FOUNDER_TEST_WEB_CLIENT_ID` com o ID do cliente OAuth Web. Use a mesma referência no Cloud Shell ao executar `setup-founder.py`. Substitua `PROJECT_REF` nos exemplos pelo identificador do ambiente de testes.

## Jogo principal · prévia com vendas desativadas

O jogo abre a mesma prévia pela estrela do menu móvel e por **Sobre**. No layout de computador, use **Banco de Dados → Fundador · Prévia gratuita**. No Android, **Consultar pacote no Google Play** inicia uma consulta de produtos permanentes do próprio aplicativo. O painel não inicia cobrança, não busca preços, não consome produtos, não confirma pedidos e não envia recibos ao Supabase de testes. O interesse continua opcional e local.

O produto `founder_pack` está cadastrado com a opção `founder-standard` inativa. O produto `founder_test` pertence ao app de testes e não migra.

**Entrar com o Google e verificar pacote** abre o seletor do Credential Manager. Sem compra local, a consulta não libera visuais. Após a primeira resposta autenticada `ENTITLED`, a nave local do núcleo, o propulsor e o emblema mudam automaticamente. Fechar a janela durante o login cancela a solicitação. Após a ativação, a sessão continua mesmo com a janela fechada e consulta novamente a cada 60 segundos. Uma negativa, um erro ou 120 segundos sem renovação encerram a ativação. Para voltar, verifique novamente a conta. Nenhum estado é salvo na campanha.

Para o ensaio local, execute [appearance.test.mjs](appearance.test.mjs) com `FOUNDER_RESPONSE_DIR` apontando para uma pasta temporária existente. O teste usa PostgreSQL local e respostas simuladas do Play. Execute [FounderResponseTest](commercial/FounderResponseTest.java) com essa pasta como argumento, usando o cliente Android, as classes do core e org.json no classpath. No Moto, verificar separadamente a UI e a expiração sem reativar o produto. O botão local de ativação foi retirado.

Para conferir em aparelho sem alterar a instalação da loja, use um APK de depuração separado do código principal, sem `-PfounderProbe`. Confira a identidade do pacote antes de instalar. Abra a estrela, consulte o inventário, feche e reabra a prévia por **Sobre**. Verifique que a resposta de uma consulta anterior não reaparece, que nenhum pagamento é oferecido e que a campanha não recebe benefícios. A consulta em um APK separado representa o inventário desse APK e não comprova o catálogo da versão publicada.

## AAB para a faixa de teste interno

A atualização de teste 2.0.7-fundador (207) usa o pacote com.orbital.peterson.foundertest em ARM64 e x86_64. O arquivo de saída é `deploy/android/Orbital-Fundador-Testes-207.aab`. Preserve os pacotes anteriores.

1. No Google Cloud do cliente Web do Orbital, verificar o cliente OAuth Android para esse pacote e o SHA-1 do certificado de assinatura do app na Play Console. A chave de envio é distinta. Conferir se GOOGLE_CLIENT_ID no Supabase corresponde à audiência Web em `FOUNDER_TEST_WEB_CLIENT_ID`.
2. Instalar pelo link de teste interno com a conta licenciada da lista FOUNDER_TEST_SUBJECTS. Na primeira abertura, tocar em **Entrar com Google** e selecionar essa conta. O token fica em memória. Para mudar de conta, usar **Trocar conta Google**.
3. Aguardar o preço e autorização do servidor. Usar somente o cartão de teste. Se aparecer uma forma de pagamento real, cancelar. Seguir os cenários 5 e 6 abaixo. Nenhum recurso de campanha é entregue nesta versão.

Para gerar uma atualização no PowerShell 7, arquive o AAB e o arquivo de soma anteriores, escolha um código ainda não usado nessa ficha e execute na raiz do projeto. O build usa os binários nativos locais de release em `android/build/intermediates/stripped_native_libs/release/stripReleaseDebugSymbols/out/lib` e o cache Gradle com Billing 9.2.1.

```powershell
./tests/adb/founder/Build-PlayBundle.ps1 -VersionCode 207
./tests/adb/founder/Sign-PlayBundle.ps1
```

### Versão 207 · cancelar a troca de conta sem iniciar uma compra

1. Atualize a 206 pela faixa interna no Moto G34 5G. Confirme a versão 207 e aguarde o pacote aparecer como confirmado na conta compradora.
2. Toque em **Trocar conta Google** e pressione **Voltar** no seletor, sem escolher uma conta. Aguarde a revalidação sem tocar em **Restaurar** nem em **Entrar com Google**.
3. Confira no ADB a sequência de consulta, validação e `VERIFIED`. O painel deve voltar a mostrar o pacote confirmado e manter **Testar compra** desativado. Se a sessão tiver expirado, registre o erro de autenticação separadamente.

### Recuperação de sessão desde a versão 206

1. Após atualizar a versão 205, entre uma vez com a conta compradora e aguarde `VERIFIED`. A versão 205 não gravava o indicador de login anterior.
2. Encerre o processo sem limpar os dados. Reabra com internet, observe `SESSION_RECOVER` e confira se o Google exige escolher uma conta. Registre separadamente a seleção automática e a escolha pelo usuário. Confirme `VERIFIED` sem tocar em **Restaurar**.
3. Repita sem internet. Aguarde `SESSION_WAIT`, reconecte e confira uma única tentativa automática com a janela em primeiro plano. Fechar o painel deve cancelar a espera.
4. Com a compradora em `VERIFIED`, toque em **Trocar conta Google** e pressione Voltar no seletor. Confira nova consulta e `VERIFIED` sem login manual. Repita a troca selecionando a segunda conta. Confirme `ACCOUNT_MISMATCH` e volte à compradora pelo login manual. Não inicie compra ou reembolso.

### Troca de conta na versão 205 · sem nova compra

1. Atualize pelo teste interno no Moto G34 5G. Mantenha a conta da Play Store que possui o recibo e alterne apenas o login Google do painel do Fundador.
2. Entre com a conta compradora e confira `VERIFIED`. Reinicie o app e escolha a segunda conta autorizada.
3. Com o recibo da primeira conta disponível, confira `ACCOUNT_MISMATCH`, a mensagem sobre outra conta Google, **Testar compra** desativado e **Entrar com Google** disponível. Uma falha de comunicação deve exibir `COMMUNICATION_ERROR` e oferecer **Restaurar**.
4. Volte à conta compradora pelo botão de login e confira `VERIFIED`. Não inicie compra ou reembolso.

Reutilize a chave de envio de teste em `$HOME/.android/Orbital-FounderTest`. O arquivo `upload.dpapi` protege a senha com a conta Windows deste computador. Preserve a chave e uma cópia segura da senha antes de trocar de computador ou reinstalar o sistema. O certificado público é `upload-cert.pem`. Nunca inclua a chave ou a senha no projeto. A opção `-CreateUploadKey` serve apenas para o primeiro cadastro.

## Janela aberta após reembolso · versão 204

Após VERIFIED, a janela agenda outra consulta em 30 segundos. Ao perder o foco, adia a consulta. Ao fechar, cancela o agendamento. A consulta usa o inventário do Play e a validação do Supabase. Uma falha temporária não libera nova compra. O intervalo começa após a conclusão de cada validação.

Execute `./tests/adb/founder/Test-Reconciliation.ps1 -Serial $env:ORBITAL_ADB_DEVICE` para testar os estados na JVM e no Android e medir o temporizador na fila de mensagens do Android. O teste dura pelo menos 30 segundos e não instala APK.

Na próxima versão interna, mantenha a janela em VERIFIED durante um reembolso de teste autorizado com remoção da titularidade. Sem tocar em Restaurar, confira AUTO_REFRESH no log FounderBilling, a saída de VERIFIED e o retorno a READY após a sincronização do Play e do Supabase. Verifique que Testar compra volta a ficar disponível e que as consultas periódicas param. Não inicie outra compra.

## Recuperação em dois aparelhos e separação da campanha

1. No Supabase, conferir o número de recibos por estado e a titularidade da conta de teste. Comparar os mesmos registros após cada etapa sem copiar tokens ou identificadores para o relatório.
2. Identificar o segundo aparelho em `adb devices -l`. Usar o serial dele em todos os comandos. Instalar a versão interna pela Play Store com a conta que fez a compra. Preservar os dados de campanha existentes.
3. Antes de importar qualquer save, entrar com a mesma conta no Orbital Testes. Conferir VERIFIED, **Testar compra** desativado e uma única compra ativa. Repetir com **Restaurar**. Esse botão consulta compras e não importa a campanha.
4. Para testar a restauração de campanha, usar uma cópia de teste com progresso distinguível. Preservar o progresso local e confirmar a escolha com o jogador se houver conflito. Conferir a mudança no progresso e repetir a verificação de titularidade sem nova compra.
5. A suíte `CampaignCloudTest` exercita o formato de inventário e desbloqueios. O teste `handler.test.mjs` rejeita campos de campanha enviados ao servidor de compras. Registrar separadamente a execução nos aparelhos e os resultados locais.

## Repetição de cancelamento

Execute [replay.sql](replay.sql) inteiro no projeto de testes para verificar a função SQL em uma transação revertida. O script exige pelo menos um recibo cancelado.

No Cloud Shell de orbital-play-games, envie [replay-founder.py](replay-founder.py) e execute `python3 replay-founder.py`. Cole no prompt oculto o token copiado dos detalhes do pedido de teste já reembolsado com remoção de titularidade. Mantenha o token fora do histórico de comandos e das capturas de tela.

O script publica duas mensagens com o mesmo conteúdo e IDs distintos. Ele não solicita reembolso. Confira duas ocorrências de CANCELLATION_RECORDED e HTTP 204 nos logs do Supabase e verifique novamente a quantidade de recibos e a titularidade. Se a publicação falhar ou expirar, confira os logs antes de repetir.

## Retorno do Google Play na versão 203

Execute o teste abaixo no PowerShell 7. Ele roda a mesma classe Java na JVM local e no Android, remove o DEX temporário e preserva a instalação da loja. Os eventos são reproduzidos sem abrir o pagamento.

```powershell
./tests/adb/founder/Test-Reconciliation.ps1 -Serial $env:ORBITAL_ADB_DEVICE
```

O teste cobre cancelamento antes e depois da consulta ao inventário, confirmação, compra pendente, descarte de resultados antigos e nova tentativa. Para o ensaio completo, atualize pela faixa interna. Com a conta que já possui o pacote, confira VERIFIED e a compra bloqueada. Para repetir a aprovação sem desfazer o pedido anterior, use outra conta licenciada e autorizada sem recibo. Ao voltar da loja, aguarde a confirmação do servidor sem tocar em Restaurar.

## Verificação sem compra

Em PowerShell 7.4+, usar o ambiente x86_64 da prioridade 9 em 1600 × 900 com escala padrão. O executor exige que o pacote isolado esteja ausente e o remove ao terminar. A primeira compilação precisa de acesso ao Maven do Google. As seguintes podem omitir `-Online`.

```powershell
./tests/adb/founder/Build-Founder.ps1 -Online
./tests/adb/founder/Run-Founder.ps1 -Serial $env:ORBITAL_ADB_DEVICE -Adb D:/Android/Sdk/platform-tools/adb.exe
```

A opção adicional `-CheckServer` testa a rejeição de uma credencial inválida no projeto de teste. O roteiro abre a prévia, verifica a opção de métricas e a persistência, depois tenta a conexão, o inventário e o catálogo do Google Play. O APK fica em `android/build/preview-p10-auth/outputs/apk/debug/android-debug.apk`. As capturas ficam em `android/build/preview-p10-auth`. O log usa a tag `FounderBilling` e fica em `android/build/preview-p10-auth/billing.log`. Em Android 9 ou anterior o executor usa instalação sem streaming. A resposta global do catálogo pode ser OK e a lista de produtos vir vazia. Conferir `found` e `unfetched` antes de considerar o produto disponível. Se aparecer `unfetched=3`, o Google Play não encontrou o produto para esse pacote na consulta. Conferir o ID exato e o aplicativo selecionado no Play Console antes de testar a oferta.

## Ensaio com conta licenciada

1. Usar um projeto Supabase de teste e um cadastro de teste no Play Console para `com.orbital.peterson.foundertest`. Criar o produto único permanente `founder_test` com uma oferta padrão. Configurar a conta como [testador de licença](https://developer.android.com/google/play/billing/test). A lista interna do servidor não substitui o cadastro no Google.
2. Aplicar a migração de recibos ao banco de teste. Definir no servidor `GOOGLE_CLIENT_ID`, `FOUNDER_TEST_SUBJECTS` (identificadores Google sub separados por vírgulas) e `FOUNDER_TEST_SERVICE_ACCOUNT` (JSON da conta de serviço autorizada para o pacote de teste). O serviço usa também `SUPABASE_URL` e `SUPABASE_SERVICE_ROLE_KEY`. Publicar somente a função founder-test no projeto de teste autorizado. A função autentica o ID token Google diretamente, portanto configurar o gateway dessa função para aceitar esse tipo de token sem exigir JWT do Supabase. Não alterar outras funções.
3. No APK de depuração, o login pelo Google exige também o SHA-1 da assinatura de depuração no cliente OAuth Android. Como alternativa exclusiva de depuração, instalar o APK isolado manualmente. Provisionar no diretório interno files do pacote o arquivo temporário `founder-session.json` com os campos `project` (referência Supabase de 20 caracteres) e `idToken` (ID token temporário da conta licenciada para a audiência configurada). Usar armazenamento privado via run-as. Nunca incluir tokens em comandos, logs, Git ou capturas. Não copiar credenciais de serviço para o Android.
4. Iniciar a atividade com o comando abaixo. Se necessário, tocar na abertura do jogo. A tela de teste é separada da prévia gratuita.

```powershell
adb -s $env:ORBITAL_ADB_DEVICE shell am start -W -S -n com.orbital.peterson.foundertest/orbital.android.AndroidLauncher --ez founder false --ez billing true
```

5. Conferir o preço localizado. Usar apenas métodos marcados pelo Google como teste. Cancelar imediatamente se aparecer um meio real. Exercitar cancelamento, cartão de teste recusado, aprovação lenta e aprovação normal. Enquanto pendente, nenhuma concessão deve existir. Depois da aprovação, verificar um recibo e confirmação no servidor. Restaurar e reabrir sem criar outra linha. Repetir após reinstalação e em outro aparelho com a mesma conta, renovando a sessão privada. Remover o pacote isolado após o teste.
6. Verificar reembolso separadamente. Se o recibo sumir do inventário, a ausência isolada não comprova cancelamento. Configurar a reconciliação descrita abaixo e confirmar o estado na API do Google Play. Uma concessão antiga sem recibo bloqueia nova compra e exige revisão do servidor.

## Notificações de teste e reembolsos

### Supabase

A função `founder-notifications` de orbital-testes recebe o envelope JSON do Pub/Sub, valida o token OIDC do Google e consulta o Android Publisher antes de atualizar o recibo. Somente compras de teste do pacote autorizado são aceitas. Os parâmetros cadastrados são públicos e identificam a assinatura. A chave privada permanece no Supabase.

| Nome | Valor |
|---|---|
| FOUNDER_PUSH_EMAIL | `orbital-founder-test-push@orbital-play-games.iam.gserviceaccount.com` |
| FOUNDER_PUSH_SUBSCRIPTION | `projects/orbital-play-games/subscriptions/orbital-founder-test-push` |
| FOUNDER_PUSH_AUDIENCE | `https://PROJECT_REF.supabase.co/functions/v1/founder-notifications` |

Para republicar após alterações, usar o comando abaixo na raiz. O parâmetro de JWT permite que o código valide o token do Google em vez de exigir uma sessão do Supabase. Manter as outras funções intactas.

```powershell
npx supabase@2 functions deploy founder-notifications --project-ref PROJECT_REF --use-api --no-verify-jwt
```

### Google Cloud

1. No [Cloud Shell](https://shell.cloud.google.com/?project=orbital-play-games), fazer upload de [setup-founder.py](setup-founder.py) e executar `python3 setup-founder.py`. A conta que executa precisa poder configurar o Pub/Sub, criar a identidade de envio e usá-la na assinatura. O script confere o número do projeto e não cria chaves privadas.
2. Confirmar a assinatura `orbital-founder-test-push` no [Pub/Sub](https://console.cloud.google.com/cloudpubsub/subscription/list?project=orbital-play-games). Conferir [autenticação](https://cloud.google.com/pubsub/docs/authenticate-push-subscriptions), audiência e URL iguais ao valor acima, envelope JSON habilitado e prazo de 60 segundos. As tentativas usam intervalos de 10 a 600 segundos. Após aproximadamente dez falhas, consultar a assinatura `orbital-founder-test-review` do tópico `orbital-founder-test-dlq`. Não compartilhar tokens ou conteúdo de recibos.
3. A conta de envio só identifica o push. O agente de serviço do Pub/Sub pode emitir tokens para essa conta, encaminhar mensagens à fila de falhas e confirmar a entrega na assinatura de origem. A conta do Google Play tem permissão de publicação no tópico de testes.

### Reentregas e fila de falhas do Pacote Fundador

Use o gcloud autenticado no projeto de testes. Execute na raiz com Python 3.11 ou posterior. A conferência inicial lê a configuração do push autenticado, a assinatura de revisão, os parâmetros de reentrega e os vínculos diretos do agente do Pub/Sub.

```powershell
python -B tests/adb/founder/probe_retry.py
```

Para provocar uma falha controlada, execute uma única vez o comando abaixo. Ele publica uma mensagem sintética com UUID, sem recibo, conta ou token de compra. A combinação inválida de dois tipos de notificação faz o handler responder HTTP 400 antes de chamar o Android Publisher ou abrir o banco.

```powershell
python -B -u tests/adb/founder/probe_retry.py --send
```

Guarde o UUID impresso como **Sonda**. Em caso de interrupção, substitua `UUID` pelo valor impresso e retome com `python -B -u tests/adb/founder/probe_retry.py --observe UUID`. Não repita a publicação para retomar a espera.

O observador consulta a assinatura de revisão por até 45 minutos. Só confirma a mensagem com conteúdo idêntico ao enviado, projeto e assinatura de origem esperados e contador de pelo menos duas entregas. Outras mensagens ficam sem confirmação e podem levar até o fim do prazo de ACK para reaparecer. Se encontrar apenas mensagens alheias, o observador para. Não confirme ou exclua recibos para liberar a fila.

No [Cloud Monitoring](https://console.cloud.google.com/monitoring/metrics-explorer?project=orbital-play-games), confira as métricas de `subscription/push_request_count`, `subscription/dead_letter_message_count` e `subscription/num_undelivered_messages`. As métricas agregam tráfego e podem atrasar. Use os [atributos de encaminhamento](https://docs.cloud.google.com/pubsub/docs/dead-letter-topics) da própria mensagem para comprovar as tentativas. O limite é aproximado.

### Google Play Console

1. Selecionar apenas `com.orbital.peterson.foundertest`. Em Monetizar com o Google Play, abrir Configuração da monetização e ativar as [notificações em tempo real](https://developer.android.com/google/play/billing/getting-ready). Incluir produtos únicos e compras anuladas. Usar o tópico completo `projects/orbital-play-games/topics/orbital-founder-test`.
2. Enviar uma notificação de teste e salvar a configuração. Conferir no [Supabase](https://supabase.com/dashboard/project/PROJECT_REF/functions/founder-notifications/logs) o evento TEST_RECEIVED e a resposta 204 na invocação correspondente. O diagnóstico não altera recibos. Um 204 de evento ignorado, isoladamente, não confirma o diagnóstico.
3. Se o servidor responder 401 ou 403, verificar identidade, audiência e assinatura. Em caso de 503, conferir a lista de testadores, credenciais e o estado da compra no Google. Manter a conta autorizada até concluir a reconciliação. A notificação de cancelamento precisa de confirmação independente do Android Publisher.
4. Após autorização para reembolsar e revogar um pedido de teste, conferir CANCELLATION_RECORDED e estado CANCELLED. Conferir novamente após restaurar no Android. Uma notificação atrasada não pode reativar o mesmo recibo. O app 203 não possui benefícios reais na campanha.

Consulta sem dados pessoais no SQL Editor para comparar antes e depois do teste.

```sql
select status, count(*) as recibos from public.founder_test_receipts group by status;
```

## Testes do servidor

Rodar na raiz com Node 24 e PGlite 0.6.3 instalado ou `PGLITE_URL` apontando para o módulo local. As respostas do Android Publisher são simuladas. Não é necessário acesso ao Play Console.

```powershell
python -B -m unittest discover -s tests/adb/founder -p 'test_*.py'
node --test --test-concurrency=1 tests/adb/founder/*.test.mjs
deno check --node-modules-dir=none --no-lock supabase/functions/founder-test/index.ts supabase/functions/founder-notifications/index.ts
```
