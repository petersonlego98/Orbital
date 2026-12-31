# Compilar e distribuir o Orbital 3.0.5

## Windows x64

Use um checkout limpo, PowerShell 7, JDK 21 com `jpackage`, MSVC x64 e Windows SDK. O script encontra o Visual Studio pelo `vswhere.exe`. O primeiro build precisa de internet para baixar as dependências.

Na raiz do projeto, gere o ícone e os sprites antes de empacotar. O conversor também regenera a arte do projeto. Execute em uma cópia dedicada à distribuição.

```powershell
java tools/ArtConverter.java
.\gradlew.bat :tools:pack
.\gradlew.bat -PorbitalServicesOff=true :desktop:dist
.\installer\build.ps1
```

O Gradle cria `desktop/build/libs/Orbital.jar`. O script [build.ps1](../installer/build.ps1) prepara uma imagem com Java 21 e limite de heap de 1536 MiB. O [compilador do instalador](../installer/compile-msvc.ps1) usa `rc.exe` e `cl.exe` com o runtime estático.

- `build/installer-3.0.5/OrbitalSetup.exe` instala o jogo para a conta atual.
- `build/installer-3.0.5/payload/` contém o jogo, o runtime, as licenças e a documentação.
- `build/Orbital-3.0.5-win64-usuario.zip` reúne os dois itens. Extraia tudo antes de instalar.

Para repetir o empacotamento, arquive o ZIP e o diretório da versão anterior. Consulte [Instalação por usuário](INSTALADOR_SEM_ADMIN.md) para os comandos do instalador.

## Android

Instale o Android SDK 36 e o NDK especificado em `android/build.gradle`. Depois de gerar os sprites, execute o comando abaixo.

```powershell
.\gradlew.bat -PorbitalServicesOff=true :android:assembleDebug
```

O APK em `android/build/outputs/apk/debug/android-debug.apk` usa a assinatura de depuração e o pacote `com.orbital.peterson.debug`. O parâmetro acima desativa Cloudflare, Supabase e EOS e dispensa o SDK do EOS. Use apenas o caminho do SDK no `local.properties` da cópia de distribuição.

## Verificação antes de publicar

Confira a versão, a assinatura do APK e a estrutura do ZIP. Calcule o SHA-256 de cada pacote com `Get-FileHash` e publique os arquivos `.sha256` ao lado dos binários. Use as [notas da versão](RELEASE_NOTES_v3.0.5.md) e confira se a tag aponta para o código usado na compilação.

## Checklist de Distribuição GPLv3

Antes de publicar qualquer binário, confirme que:

- [ ] `LICENSE` contém o texto da GPLv3.
- [ ] `README.md` descreve o fork, a origem e a licença do projeto.
- [ ] `THIRD_PARTY_LICENSES/GPL-3.0.txt` também está presente.
- [ ] `CREDITS.md` credita Anuken, a comunidade original e os colaboradores do fork.
- [ ] `NOTICE.txt` informa onde o código-fonte correspondente pode ser obtido.
- [ ] `THIRD_PARTY_LICENSES/libraries.txt` e `assets.txt` acompanham a instalação.
- [ ] `THIRD_PARTY_LICENSES/fonts.txt`, `creative-commons.txt`, `OFL-1.1.txt`,
      `MIT-ProggyCleanTT.txt`, `MIT-Original-Sounds.txt` e `manifest.csv`
      acompanham a instalação.
- [ ] `python tools/audit_assets.py --check` retorna código 0 (ou
      `.\gradlew.bat checkAssetLicenses`).
- [ ] O código-fonte correspondente à versão publicada está acessível no repositório do fork.
