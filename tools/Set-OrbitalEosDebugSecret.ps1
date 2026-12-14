param(
    [string]$SecretFile = (Join-Path $env:LOCALAPPDATA 'Orbital/eos-client-secret.txt'),
    [string]$Serial
)

$ErrorActionPreference = 'Stop'
$package = 'com.orbital.peterson.debug'
$device = @()
if ($Serial) {
    $device = @('-s', $Serial)
}

if (-not (Test-Path -LiteralPath $SecretFile -PathType Leaf)) {
    throw "Salve o ClientSecret do cliente EOS em $SecretFile."
}
$secret = [IO.File]::ReadAllText((Resolve-Path -LiteralPath $SecretFile).ProviderPath).Trim()
if ($secret -cnotmatch '\A[!-~]{1,64}\z') {
    throw 'O ClientSecret deve ocupar uma linha de até 64 caracteres ASCII.'
}

# Pass the credential over stdin so it stays out of command arguments and intent extras.
$writePrivateFile = 'run-as com.orbital.peterson.debug sh -c ''umask 077; mkdir -p no_backup && tmp=$(mktemp no_backup/.eos-client-secret.XXXXXX) && { if cat > "$tmp" && mv -f "$tmp" no_backup/eos-client-secret.txt; then exit 0; else rm -f "$tmp"; exit 1; fi; }'''
try {
    $secret | adb @device shell -T $writePrivateFile
    if ($LASTEXITCODE -ne 0) {
        throw 'Falha ao gravar no armazenamento privado do Orbital debug.'
    }
} finally {
    Remove-Variable secret
}

adb @device shell am force-stop $package
if ($LASTEXITCODE -ne 0) { throw 'Falha ao parar o Orbital debug.' }
adb @device shell am start -W -n "$package/orbital.android.AndroidLauncher"
if ($LASTEXITCODE -ne 0) { throw 'Falha ao abrir o Orbital debug.' }
