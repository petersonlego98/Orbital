# Pacote Fundador no Android de teste

## Verificação sem compra

Em PowerShell 7.4+, usar o ambiente x86_64 da prioridade 9 em 1600 × 900 com escala padrão. O executor exige que o pacote isolado esteja ausente e o remove ao terminar. A primeira compilação precisa de acesso ao Maven do Google. As seguintes podem omitir `-Online`.

```powershell
./tests/adb/founder/Build-Founder.ps1 -Online
./tests/adb/founder/Run-Founder.ps1 -Serial 192.168.4.8:5556 -Adb D:/Android/Sdk/platform-tools/adb.exe
```

O roteiro abre a prévia, verifica a opção de métricas e a persistência, depois tenta a conexão, o inventário e o catálogo do Google Play. O APK fica em `android/build/preview-p10/outputs/apk/debug/android-debug.apk`. As capturas ficam em `android/build/preview-p10`. O log usa a tag `FounderBilling` e fica em `android/build/preview-p10/billing.log`. Em Android 9 ou anterior o executor usa instalação sem streaming. A resposta global do catálogo pode ser OK e a lista de produtos vir vazia. Conferir `found` e `unfetched` antes de considerar o produto disponível. Se aparecer `unfetched=3`, o Google Play não encontrou o produto para esse pacote na consulta. Conferir o ID exato e o aplicativo selecionado no Play Console antes de testar a oferta.

## Ensaio com conta licenciada

1. Usar um projeto Supabase de teste e um cadastro de teste no Play Console para `com.orbital.peterson.foundertest`. Criar o produto único permanente `founder_test` com uma oferta padrão. Configurar a conta como [testador de licença](https://developer.android.com/google/play/billing/test). A lista interna do servidor não substitui o cadastro no Google.
2. Aplicar a migração de recibos ao banco de teste. Definir no servidor `GOOGLE_CLIENT_ID`, `FOUNDER_TEST_SUBJECTS` (identificadores Google sub separados por vírgulas) e `FOUNDER_TEST_SERVICE_ACCOUNT` (JSON da conta de serviço autorizada para o pacote de teste). O serviço usa também `SUPABASE_URL` e `SUPABASE_SERVICE_ROLE_KEY`. Publicar somente a função founder-test no projeto de teste autorizado. A função autentica o ID token Google diretamente, portanto configurar o gateway dessa função para aceitar esse tipo de token sem exigir JWT do Supabase. Não alterar outras funções.
3. Instalar o APK isolado manualmente. Provisionar no diretório interno files do pacote o arquivo temporário `founder-session.json` com os campos `project` (referência Supabase de 20 caracteres) e `idToken` (ID token temporário da conta licenciada para a audiência configurada). Usar armazenamento privado via run-as. Nunca incluir tokens em comandos, logs, Git ou capturas. Não copiar credenciais de serviço para o Android.
4. Iniciar a atividade com o comando abaixo. Se necessário, tocar na abertura do jogo. A tela de teste é separada da prévia gratuita.

```powershell
adb -s 192.168.4.8:5556 shell am start -W -S -n com.orbital.peterson.foundertest/orbital.android.AndroidLauncher --ez founder false --ez billing true
```

5. Conferir o preço localizado. Usar apenas métodos marcados pelo Google como teste. Cancelar imediatamente se aparecer um meio real. Exercitar cancelamento, cartão de teste recusado, aprovação lenta e aprovação normal. Enquanto pendente, nenhuma concessão deve existir. Depois da aprovação, verificar um recibo e confirmação no servidor. Restaurar e reabrir sem criar outra linha. Repetir após reinstalação e em outro aparelho com a mesma conta, renovando a sessão privada. Remover o pacote isolado após o teste.
6. Verificar reembolso separadamente. Se o recibo sumir do inventário, a ausência isolada não comprova cancelamento. Configurar a reconciliação descrita abaixo e confirmar o estado na API do Google Play. Uma concessão antiga sem recibo bloqueia nova compra e exige revisão do servidor.

## Notificações de teste e reembolsos

1. Configurar [notificações em tempo real do Google Play](https://developer.android.com/google/play/billing/rtdn-reference) no pacote isolado. Incluir produtos únicos. Usar um tópico de teste com permissão de publicação restrita ao Google Play e uma assinatura push exclusiva com envelope JSON.
2. Publicar a função `founder-notifications` somente no projeto autorizado. O gateway precisa encaminhar o token OIDC do Google sem exigir um segundo JWT do Supabase. A função verifica a assinatura Google, emissor, validade, audiência e e-mail verificado da conta de serviço do push. Usar [push autenticado do Pub/Sub](https://cloud.google.com/pubsub/docs/authenticate-push-subscriptions). Definir `FOUNDER_PUSH_EMAIL` com o e-mail da conta de push, `FOUNDER_PUSH_AUDIENCE` com a audiência exata e `FOUNDER_PUSH_SUBSCRIPTION` com o nome completo `projects/PROJETO/subscriptions/ASSINATURA`. Usar audiência diferente do cliente Android. Não conceder à conta de push acesso ao Android Publisher.
3. Configurar repetição com atraso crescente e uma fila de mensagens não processadas. O servidor consulta o recibo novamente antes de registrar a compra ou o cancelamento. A resposta 503 solicita nova entrega se o Google ainda não refletir o cancelamento, se a confirmação falhar ou se não for possível validar a conta. Não remover a conta de teste da lista antes de reconciliar reembolsos. Investigar mensagens que esgotarem as tentativas sem registrar tokens em logs.
4. Enviar a notificação de diagnóstico do Play Console. Ela deve receber 204 sem escrever recibos. Depois testar aprovação, reenvio e reembolso com uma conta licenciada. Confirmar uma linha por token, revogação após cancelamento e ausência de reativação por mensagens atrasadas. Uma compra marcada como teste é obrigatória mesmo para notificações autenticadas.

## Testes do servidor

Rodar na raiz com Node 24 e PGlite 0.6.3 instalado ou `PGLITE_URL` apontando para o módulo local. As respostas do Android Publisher são simuladas. Não é necessário acesso ao Play Console.

```powershell
node --test --test-concurrency=1 tests/adb/founder/*.test.mjs
deno check --node-modules-dir=none --no-lock supabase/functions/founder-test/index.ts supabase/functions/founder-notifications/index.ts
```
