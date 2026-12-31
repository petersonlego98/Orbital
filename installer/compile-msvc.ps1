param([Parameter(Mandatory)][string]$OutputDirectory)
$ErrorActionPreference = 'Stop'
$source = Join-Path $PSScriptRoot 'src'
$icons = Join-Path $PSScriptRoot '..\deploy'
$vswhere = Join-Path ([Environment]::GetFolderPath('ProgramFilesX86')) 'Microsoft Visual Studio\Installer\vswhere.exe'
$install = & $vswhere -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
if(!$install){ throw 'Install Visual Studio C++ x64 build tools and Windows SDK.' }
$vcvars = Join-Path $install 'VC\Auxiliary\Build\vcvars64.bat'
$settings = & cmd.exe /d /c "call `"$vcvars`" >nul && set"
if($LASTEXITCODE){ throw 'vcvars64.bat failed.' }
foreach($line in $settings){
    if($line -match '^([^=]+)=(.*)$'){ [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process') }
}
New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
Push-Location -LiteralPath $OutputDirectory
try{
    & rc.exe /nologo /I $icons /I $source /fo app.res "$source\app.rc"
    if($LASTEXITCODE){ throw 'Resource compilation failed.' }
    & cl.exe /nologo /std:c++17 /EHsc /O2 /utf-8 /MT /DNOMINMAX /FeOrbitalSetup.exe "$source\main.cpp" app.res `
        /link /SUBSYSTEM:WINDOWS /MANIFEST:NO comctl32.lib shell32.lib ole32.lib uuid.lib advapi32.lib user32.lib gdi32.lib kernel32.lib
    if($LASTEXITCODE){ throw 'MSVC compilation failed.' }
}finally{
    Pop-Location
}
