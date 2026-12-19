# SDK EOS no Android — provisionamento

O SDK do Epic Online Services é proprietário e **não é versionado** neste repositório.
O build Android funciona sem ele: `android/build.gradle` detecta a ausência do AAR e
`android/jni/CMakeLists.txt` compila `eos_bridge.cpp` com stubs no-op
(`ORBITAL_EOS_UNAVAILABLE`). Nesse caso `EosBridge.isAvailable()` retorna `false`,
`EosNetProvider` usa apenas o `ArcNetProvider` e o jogo segue com o multiplayer
TCP/LAN normal.

## Habilitar EOS no build

1. Baixe o **EOS SDK for Android** no Epic Developer Portal
   (*Epic Games Developer Portal → SDKs → EOS SDK*). O download exige conta de
   desenvolvedor; aceite os termos de distribuição da Epic antes de copiar os
   arquivos.
2. Extraia o SDK para `android/jni/eos-sdk/`. O layout esperado é:

   ```
   android/jni/eos-sdk/
   └── SDK/
       ├── Include/                       # eos_sdk.h, eos_init.h, eos_connect.h, eos_p2p.h, eos_lobby.h
       ├── Include/Android/
       └── Bin/Android/static-stdc++/
           ├── aar/eossdk-StaticSTDC-release.aar
           └── jni/<ABI>/libEOSSDK.so      # arm64-v8a e x86_64
   ```

   A variante `static-stdc++` é a usada pelo módulo por ser compatível com a
   toolchain NDK configurada (`ndkVersion 28.2.13676358`).
3. Limpe o build anterior para que o Gradle e o CMake reavaliem a detecção.
   O cache de configuração do CMake fica em `android/.cxx/` e **não é removido**
   pelo `:android:clean`:

   ```powershell
   .\gradlew.bat :android:clean
   Remove-Item -Recurse -Force android\.cxx
   .\gradlew.bat :android:assembleDebug
   ```

   O mesmo vale ao remover o SDK: sem apagar `.cxx/`, o Ninja pode continuar
   procurando `libEOSSDK.so` de uma configuração anterior.

   O AAR é descompactado automaticamente pela tarefa `unzipEosAar` em
   `android/build/unpacked/eossdk-StaticSTDC-release`; é dali que o CMake lê
   `libEOSSDK.so` para cada ABI. ABIs sem a biblioteca (`armeabi-v7a`, `x86`)
   recebem os stubs no-op e continuam instaláveis.
4. Confira no log do build a presença de `libEOSSDK.so` e `liborbital_eos.so` no
   APK/AAB final.

## Credenciais

O EOS está **desativado por padrão**. Os IDs públicos (product/sandbox/deployment/client), a URL
de troca de token e o web client ID ficam em `local.properties` (gitignored) e só são injetados no
APK quando `orbital.service.eos=true`. Com o flag desligado, `strings.xml` e o próprio APK não
carregam nenhum desses valores. Para reativar, descomente o flag em `local.properties`, preencha
as chaves `orbital.eos.*` / `orbital.gpgs.webClientId` e recompile.

A credencial de servidor e o segredo OAuth do Worker ficam no backend.

O `ClientSecret` do cliente de jogo vai dentro do app: o SDK não cria a plataforma sem ele.
Ele vem de `orbital.eosClientSecret` em `local.properties` e é injetado como
`R.string.eos_client_secret` quando `orbital.service.eos=true` (debug e release). Qualquer
pessoa consegue extraí-lo do APK, então a proteção é a política do cliente no Developer
Portal: use uma política de cliente de jogo, nunca de servidor confiável. Um build sem essa
chave (por exemplo o do CI, que não tem `local.properties`) sai com o EOS desligado.

No Android debug, um arquivo no armazenamento privado do app, fora do backup, substitui o
valor embutido. A versão de release não lê esse arquivo.

Para gerar um artefato público sem nenhum valor de `local.properties` (URLs, IDs e segredo
do EOS), passe `-PorbitalServicesOff=true` ao Gradle, por exemplo:
`.\gradlew.bat :android:assembleDebug -PorbitalServicesOff=true` ou
`.\gradlew.bat :android:bundleRelease -PorbitalServicesOff=true`.

### Provisionar o cliente de jogo no Moto G34

1. Use o `ClientSecret` do mesmo cliente associado a `orbital.eos.clientId` em
   `local.properties`. No Developer Portal, o cliente de jogo deve ter política
   restrita e exigir usuário autenticado.
2. Salve apenas o valor em `%LOCALAPPDATA%\Orbital\eos-client-secret.txt`, fora
   do repositório. Com o APK debug instalado e o aparelho autorizado no ADB, rode:

   ```powershell
   .\tools\Set-OrbitalEosDebugSecret.ps1
   ```

3. O script envia o valor pela entrada padrão do ADB, grava
   `no_backup/eos-client-secret.txt` usando o usuário do app e reinicia o debug.
   No logcat, confirme `Debug game-client credential loaded` e `Platform initialized: true`.
   Em seguida, confirme o login EOS Connect pelo Play Games e crie uma sala em
   **Battle Royale**. Use outro aparelho autenticado para validar a entrada e a
   troca de pacotes.

O Play Games precisa de uma credencial Android vinculada ao pacote e à assinatura
do APK instalado. Para o APK debug testado no Moto G34, o pacote é
`com.orbital.peterson.debug` e o SHA-1 do certificado é
`40:EE:E5:88:6A:BA:0D:DE:27:86:96:BD:96:D6:B8:61:48:A3:14:E3`.
Vincule esse cliente Android ao jogo do Play Games Services e confirme a conta
na lista de testers. O SHA-1 acima é do APK local e pode mudar em outro computador.
[Configuração oficial do Play Games Services](https://developer.android.com/games/pgs/console/setup?hl=pt-br).

Para retirar a credencial do Moto G34 ao terminar, pare o debug e rode
`adb shell run-as com.orbital.peterson.debug rm -f no_backup/eos-client-secret.txt`.

> O diretório `android/jni/eos-sdk/` está no `.gitignore`: nunca versionar binários
> do SDK da Epic.
