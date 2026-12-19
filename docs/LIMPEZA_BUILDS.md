# Limpeza de builds (Windows / PowerShell)

Os builds do Orbital acumulam classes, relatórios, arquivos temporários e saídas do R8 em vários diretórios `build/`. Com o tempo isso consume memória/disco e pode causar falhas como:

- `Failed to clean up stale outputs`
- `Unable to delete directory ...\build\classes\java\main`
- compilação lenta ou testes pulados por processos que ainda seguram arquivos.

## Regra prática

Sempre que o Gradle falhar com erro de limpeza, **apague os diretórios de build e rode novamente**. Eles são totalmente regeneráveis — nunca apague `core/src`, `assets`, `deploy/` ou o `.git`.

## Limpeza rápida (antes de cada rodada longa)

Na raiz do projeto:

```powershell
Remove-Item -Recurse -Force core\build\classes -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force desktop\build -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force tests\build -ErrorAction SilentlyContinue
```

Use `--no-daemon` para não deixar um daemon com o classpath antigo preso:

```powershell
.\gradlew.bat :tests:test --no-daemon --console=plain
.\gradlew.bat :android:assembleDebug --no-daemon --console=plain
```

## Limpeza completa (quando o disco/memória está alto)

```powershell
Remove-Item -Recurse -Force core\build -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force desktop\build -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force android\build -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force tests\build -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force annotations\build -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force build -ErrorAction SilentlyContinue
```

Depois disso, o próximo build é mais lento (recompila tudo), mas volta a um estado limpo e previsível.

## O que **não** apagar

| Caminho | Motivo |
|---|---|
| `deploy/` | APKs e hashes entregues ao aparelho |
| `core/assets/` | sprites, bundles e dados do jogo |
| `core/src`, `android/src`, `desktop/src`, `tests/src` | código-fonte |
| `.gradle/` | cache do Gradle; apagar causa download e recompilação completa |
| `~/.gradle/caches/` | dependências baixadas; não é necessário para o dia a dia |

## Sintomas já vistos neste projeto

- `:core:compileJava` falha ao apagar `core\build\classes\java\main` → remover `core\build\classes` e recompilar.
- `:desktop:compileJava` falha ao limpar saídas antigas → remover `desktop\build`.
- `:tests:test` falha ao apagar `tests\build\test-results\test\binary` → remover `tests\build`.

## Rotina recomendada

1. Antes de uma bateria de testes: limpar `core\build\classes`, `desktop\build` e `tests\build`.
2. Depois de vários builds seguidos: limpeza completa.
3. Sempre gerar o APK com `--no-daemon`.
4. Ao final, confirmar com `git status` que só os arquivos de código pretendidos mudaram — diretórios `build/` são gerados e não devem virar commit.
5. Antes de empacotar APK/AAB, remover de `core/assets/` logs de crash (`hs_err_pid*.log`, `replay_pid*.log`) e a pasta local `core/assets/config/`; eles são gerados por execuções locais e não devem entrar em artefatos públicos.
