param([Parameter(Mandatory)][string]$Executable)
$ErrorActionPreference = 'Stop'
$exe = (Get-Item -LiteralPath $Executable).FullName
if ([IO.Path]::GetExtension($exe) -ne '.exe') { throw 'Informe o executável do Orbital.' }
$key = 'HKCU:\Software\Classes\orbital'
$command = "$key\shell\open\command"
$value = '"' + $exe + '" "--mp-link=%1"'
if (Test-Path $key) {
    if ((Test-Path $command) -and (Get-Item $command).GetValue('') -eq $value) { return }
    throw 'O protocolo orbital já está registrado. Verifique o aplicativo associado antes de alterá-lo.'
}
New-Item $command -Force | Out-Null
Set-Item $key -Value 'URL:Orbital'
New-ItemProperty $key -Name 'URL Protocol' -Value '' | Out-Null
Set-Item $command -Value $value
if ((Get-Item $command).GetValue('') -ne $value) { throw 'Falha ao registrar o protocolo orbital.' }
