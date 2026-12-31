# Run in PowerShell 7 after :tools:pack and :desktop:dist.
$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath (Join-Path $PSScriptRoot '..')
try{
    $version = '3.0.5'
    $out = Join-Path $PWD "build/installer-$version"
    $zip = "$PWD/build/Orbital-$version-win64-usuario.zip"
    if((Test-Path -LiteralPath $out) -or (Test-Path -LiteralPath $zip)){ throw 'Archive the previous output before rebuilding.' }
    if(!(Test-Path deploy/orbital.ico)){ throw 'Generate deploy/orbital.ico with java tools/ArtConverter.java.' }
    $stage = Join-Path $PWD ("build/packaging/" + [guid]::NewGuid())
    New-Item -ItemType Directory -Path "$stage/input" -Force | Out-Null
    Copy-Item -LiteralPath desktop/build/libs/Orbital.jar -Destination "$stage/input"
    & pwsh -NoProfile -File "$PSScriptRoot/compile-msvc.ps1" -OutputDirectory "$stage/setup"
    if($LASTEXITCODE){ throw 'Installer compilation failed.' }
    & jpackage --type app-image --name Orbital --app-version $version --input "$stage/input" `
        --main-jar Orbital.jar --main-class orbital.desktop.DesktopLauncher --icon deploy/orbital.ico `
        --dest $stage --java-options "-Djpackage.app-version=$version" --java-options '-Xmx1536m' `
        --java-options '-XX:+ShowCodeDetailsInExceptionMessages'
    if($LASTEXITCODE){ throw 'jpackage failed.' }
    $app = Join-Path $stage 'Orbital'
    Copy-Item -LiteralPath LICENSE,README.md,CREDITS.md,NOTICE.txt,docs/PRIVACIDADE.html -Destination $app
    Copy-Item -LiteralPath THIRD_PARTY_LICENSES -Destination $app -Recurse
    New-Item -ItemType Directory -Path "$app/docs" | Out-Null
    Copy-Item -LiteralPath docs/LICENCIAMENTO_ASSETS.md,docs/auditoria-licencas-2026-11.md,docs/BUILD_EXECUTAVEL.md,"docs/RELEASE_NOTES_v$version.md" -Destination "$app/docs"
    New-Item -ItemType Directory -Path $out | Out-Null
    Move-Item -LiteralPath "$stage/setup/OrbitalSetup.exe" -Destination $out
    Move-Item -LiteralPath $app -Destination "$out/payload"
    [IO.Compression.ZipFile]::CreateFromDirectory($out, $zip)
}finally{
    Pop-Location
}
