# Artefatos Android — pasta fixa

> Em PowerShell, defina `$env:ORBITAL_ADB_DEVICE` com o endereço e a porta do aparelho de teste.

Todos os APK/AAB distribuíveis ficam em **`deploy/android/`** (já está no `.gitignore`).
Nada de `.apk`/`.aab` na raiz do projeto. As saídas do Gradle em
`android/build/outputs/` são rascunho regenerável — copie para `deploy/android/`
com os nomes abaixo antes de distribuir.

## Nomes

| Arquivo | O que é |
| --- | --- |
| `Orbital-<versão>-unsigned.aab` | Bundle de release sem assinatura (artefato para assinar/publicar) |
| `Orbital-<versão>-unsigned-signed.aab` | O mesmo AAB assinado com a chave de upload (gerado na assinatura, ao lado do unsigned) |
| `Orbital-<versão>-unsigned.aab.sha256` | SHA-256 do AAB unsigned, lado a lado (`<hash> *<arquivo>`) |
| `mapping-<versão>.txt` | `mapping.txt` do R8 daquele build (guarde junto da versão publicada) |
| `Orbital-<versão>-release-unsigned.apk` | APK release universal sem assinatura (sideload/teste após assinar) |
| `Orbital-<versão>-debug.apk` | APK debug (`applicationIdSuffix .debug`) para teste em aparelho |

Versões antigas (AAB unsigned/assinado, `.sha256`, `mapping-<versão>.txt` e APKs
de teste avulsos) vão para **`deploy/android/_archive/`** — o que está fora de
`_archive/` é sempre a versão corrente.

## Teste em aparelho (obrigatório nos dois alvos)

Toda mudança que vai para um APK/AAB é testada em **dois** alvos `adb`, não só em um:

1. **Aparelho por USB** — o dispositivo conectado no cabo.
2. **Aparelho por Wi-Fi** — `$env:ORBITAL_ADB_DEVICE`.

```powershell
adb devices                     # confere o aparelho USB
adb connect $env:ORBITAL_ADB_DEVICE    # conecta o aparelho pela rede
adb devices                     # os dois devem aparecer como "device"
```

Com os dois conectados, escolha o alvo com `-d` (o único aparelho USB) ou
`-s $env:ORBITAL_ADB_DEVICE` (o aparelho de rede):

```powershell
adb -d install -r "android\build\outputs\apk\debug\android-debug.apk"
adb -s $env:ORBITAL_ADB_DEVICE install -r "android\build\outputs\apk\debug\android-debug.apk"
adb -d logcat
adb -s $env:ORBITAL_ADB_DEVICE logcat
```

Só considere o teste concluído quando o comportamento foi conferido nos dois.

## Como gerar (resumo)

```powershell
.\gradlew.bat :android:bundleRelease   # gera AAB unsigned em android/build/outputs/bundle/release/
.\gradlew.bat :android:assembleRelease # APK release unsigned (mesma pasta de outputs)
.\gradlew.bat :android:assembleDebug   # APK debug para o aparelho
```

Copie os artefatos da versão para `deploy/android/` com os nomes da tabela,
gere o `.sha256` do AAB unsigned e copie o `mapping.txt` do build como
`mapping-<versão>.txt`. Publique sempre a partir de `deploy/android/`.
