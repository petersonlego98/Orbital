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

O `clientSecret` **não é injetado no app em nenhuma situação**: é credencial de servidor e fica
apenas no Worker. O segredo do OAuth do Cloudflare Worker também fica apenas no Worker.

> O diretório `android/jni/eos-sdk/` está no `.gitignore`: nunca versionar binários
> do SDK da Epic.
