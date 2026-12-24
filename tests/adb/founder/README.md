# Pacote Fundador no Android de teste

## AAB para a faixa de teste interno

A atualização de teste 2.0.3-fundador (203) usa o pacote com.orbital.peterson.foundertest em ARM64 e x86_64. O arquivo de saída é `deploy/android/Orbital-Fundador-Testes-203.aab`. Preserve os pacotes anteriores.

1. No Google Cloud do cliente Web do Orbital, verificar o cliente OAuth Android para esse pacote e o SHA-1 do certificado de assinatura do app na Play Console. A chave de envio é distinta. Conferir se GOOGLE_CLIENT_ID no Supabase corresponde à audiência Web em FounderLogin.java.
2. Instalar pelo link de teste interno com a conta licenciada da lista FOUNDER_TEST_SUBJECTS. Na abertura, tocar em **Entrar com Google** e selecionar essa conta. A sessão fica em memória. Para trocar a conta, reiniciar o aplicativo.
3. Aguardar o preço e autorização do servidor. Usar somente o cartão de teste. Se aparecer uma forma de pagamento real, cancelar. Seguir os cenários 5 e 6 abaixo. Nenhum recurso de campanha é entregue nesta versão.

Para gerar uma atualização no PowerShell 7, arquive o AAB e o arquivo de soma anteriores, escolha um código ainda não usado nessa ficha e execute na raiz do projeto. O build usa os binários nativos locais de release em `android/build/intermediates/stripped_native_libs/release/stripReleaseDebugSymbols/out/lib` e o cache Gradle com Billing 9.2.1.

```powershell
./tests/adb/founder/Build-PlayBundle.ps1 -VersionCode 203
./tests/adb/founder/Sign-PlayBundle.ps1
```

Reutilize a chave de envio de teste em `$HOME/.android/Orbital-FounderTest`. O arquivo `upload.dpapi` protege a senha com a conta Windows deste computador. Preserve a chave e uma cópia segura da senha antes de trocar de computador ou reinstalar o sistema. O certificado público é `upload-cert.pem`. Nunca inclua a chave ou a senha no projeto. A opção `-CreateUploadKey` serve apenas para o primeiro cadastro.

## Retorno do Google Play na versão 203

Execute o teste abaixo no PowerShell 7. Ele roda a mesma classe Java na JVM local e no Android, remove o DEX temporário e preserva a instalação da loja. Os eventos são reproduzidos sem abrir o pagamento.

```powershell
./tests/adb/founder/Test-Reconciliation.ps1 -Serial 192.168.4.8:5556
```

O teste cobre cancelamento antes e depois da consulta ao inventário, confirmação, compra pendente, descarte de resultados antigos e nova tentativa. Para o ensaio completo, atualize pela faixa interna. Com a conta que já possui o pacote, confira VERIFIED e a compra bloqueada. Para repetir a aprovação sem desfazer o pedido anterior, use outra conta licenciada e autorizada sem recibo. Ao voltar da loja, aguarde a confirmação do servidor sem tocar em Restaurar.

## Verificação sem compra

Em PowerShell 7.4+, usar o ambiente x86_64 da prioridade 9 em 1600 × 900 com escala padrão. O executor exige que o pacote isolado esteja ausente e o remove ao terminar. A primeira compilação precisa de acesso ao Maven do Google. As seguintes podem omitir `-Online`.

```powershell
./tests/adb/founder/Build-Founder.ps1 -Online
./tests/adb/founder/Run-Founder.ps1 -Serial 192.168.4.8:5556 -Adb D:/Android/Sdk/platform-tools/adb.exe
```

A opção adicional `-CheckServer` testa a rejeição de uma credencial inválida no projeto de teste. O roteiro abre a prévia, verifica a opção de métricas e a persistência, depois tenta a conexão, o inventário e o catálogo do Google Play. O APK fica em `android/build/preview-p10-auth/outputs/apk/debug/android-debug.apk`. As capturas ficam em `android/build/preview-p10-auth`. O log usa a tag `FounderBilling` e fica em `android/build/preview-p10-auth/billing.log`. Em Android 9 ou anterior o executor usa instalação sem streaming. A resposta global do catálogo pode ser OK e a lista de produtos vir vazia. Conferir `found` e `unfetched` antes de considerar o produto disponível. Se aparecer `unfetched=3`, o Google Play não encontrou o produto para esse pacote na consulta. Conferir o ID exato e o aplicativo selecionado no Play Console antes de testar a oferta.

## Ensaio com conta licenciada

1. Usar um projeto Supabase de teste e um cadastro de teste no Play Console para `com.orbital.peterson.foundertest`. Criar o produto único permanente `founder_test` com uma oferta padrão. Configurar a conta como [testador de licença](https://developer.android.com/google/play/billing/test). A lista interna do servidor não substitui o cadastro no Google.
2. Aplicar a migração de recibos ao banco de teste. Definir no servidor `GOOGLE_CLIENT_ID`, `FOUNDER_TEST_SUBJECTS` (identificadores Google sub separados por vírgulas) e `FOUNDER_TEST_SERVICE_ACCOUNT` (JSON da conta de serviço autorizada para o pacote de teste). O serviço usa também `SUPABASE_URL` e `SUPABASE_SERVICE_ROLE_KEY`. Publicar somente a função founder-test no projeto de teste autorizado. A função autentica o ID token Google diretamente, portanto configurar o gateway dessa função para aceitar esse tipo de token sem exigir JWT do Supabase. Não alterar outras funções.
3. No APK de depuração, o login pelo Google exige também o SHA-1 da assinatura de depuração no cliente OAuth Android. Como alternativa exclusiva de depuração, instalar o APK isolado manualmente. Provisionar no diretório interno files do pacote o arquivo temporário `founder-session.json` com os campos `project` (referência Supabase de 20 caracteres) e `idToken` (ID token temporário da conta licenciada para a audiência configurada). Usar armazenamento privado via run-as. Nunca incluir tokens em comandos, logs, Git ou capturas. Não copiar credenciais de serviço para o Android.
4. Iniciar a atividade com o comando abaixo. Se necessário, tocar na abertura do jogo. A tela de teste é separada da prévia gratuita.

```powershell
adb -s 192.168.4.8:5556 shell am start -W -S -n com.orbital.peterson.foundertest/orbital.android.AndroidLauncher --ez founder false --ez billing true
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
| FOUNDER_PUSH_AUDIENCE | `https://jxbfzjnaotnarjsdsrmv.supabase.co/functions/v1/founder-notifications` |

Para republicar após alterações, usar o comando abaixo na raiz. O parâmetro de JWT permite que o código valide o token do Google em vez de exigir uma sessão do Supabase. Manter as outras funções intactas.

```powershell
npx supabase@2 functions deploy founder-notifications --project-ref jxbfzjnaotnarjsdsrmv --use-api --no-verify-jwt
```

### Google Cloud

1. No [Cloud Shell](https://shell.cloud.google.com/?project=orbital-play-games), fazer upload de [setup-founder.py](setup-founder.py) e executar `python3 setup-founder.py`. A conta que executa precisa poder configurar o Pub/Sub, criar a identidade de envio e usá-la na assinatura. O script confere o número do projeto e não cria chaves privadas.
2. Confirmar a assinatura `orbital-founder-test-push` no [Pub/Sub](https://console.cloud.google.com/cloudpubsub/subscription/list?project=orbital-play-games). Conferir [autenticação](https://cloud.google.com/pubsub/docs/authenticate-push-subscriptions), audiência e URL iguais ao valor acima, envelope JSON habilitado e prazo de 60 segundos. As tentativas usam intervalos de 10 a 600 segundos. Após aproximadamente dez falhas, consultar a assinatura `orbital-founder-test-review` do tópico `orbital-founder-test-dlq`. Não compartilhar tokens ou conteúdo de recibos.
3. A conta de envio só identifica o push. O agente de serviço do Pub/Sub pode emitir tokens para essa conta, encaminhar mensagens à fila de falhas e confirmar a entrega na assinatura de origem. A conta do Google Play tem permissão de publicação no tópico de testes.

### Google Play Console

1. Selecionar apenas `com.orbital.peterson.foundertest`. Em Monetizar com o Google Play, abrir Configuração da monetização e ativar as [notificações em tempo real](https://developer.android.com/google/play/billing/getting-ready). Incluir produtos únicos e compras anuladas. Usar o tópico completo `projects/orbital-play-games/topics/orbital-founder-test`.
2. Enviar uma notificação de teste e salvar a configuração. Conferir no [Supabase](https://supabase.com/dashboard/project/jxbfzjnaotnarjsdsrmv/functions/founder-notifications/logs) o evento TEST_RECEIVED e a resposta 204 na invocação correspondente. O diagnóstico não altera recibos. Um 204 de evento ignorado, isoladamente, não confirma o diagnóstico.
3. Se o servidor responder 401 ou 403, verificar identidade, audiência e assinatura. Em caso de 503, conferir a lista de testadores, credenciais e o estado da compra no Google. Manter a conta autorizada até concluir a reconciliação. A notificação de cancelamento precisa de confirmação independente do Android Publisher.
4. Após autorização para reembolsar e revogar um pedido de teste, conferir CANCELLATION_RECORDED e estado CANCELLED. Conferir novamente após restaurar no Android. Uma notificação atrasada não pode reativar o mesmo recibo. O app 203 não possui benefícios reais na campanha.

Consulta sem dados pessoais no SQL Editor para comparar antes e depois do teste.

```sql
select status, count(*) as recibos from public.founder_test_receipts group by status;
```

## Testes do servidor

Rodar na raiz com Node 24 e PGlite 0.6.3 instalado ou `PGLITE_URL` apontando para o módulo local. As respostas do Android Publisher são simuladas. Não é necessário acesso ao Play Console.

```powershell
python tests/adb/founder/test_setup.py
node --test --test-concurrency=1 tests/adb/founder/*.test.mjs
deno check --node-modules-dir=none --no-lock supabase/functions/founder-test/index.ts supabase/functions/founder-notifications/index.ts
```
