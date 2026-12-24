param([switch]$CreateUploadKey)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../../..").Path
$source = "$root/android/build-founder-play-203/outputs/bundle/release/android-release.aab"
$folder = "$HOME/.android/Orbital-FounderTest"
$vault = "$folder/upload.dpapi"
$key = "$folder/upload.p12"
$alias = 'orbital-founder-upload'
if($CreateUploadKey){
    if(Test-Path -LiteralPath $folder){ throw 'Existing signing directory. Refusing to replace the key.' }
    New-Item -ItemType Directory -Path $folder | Out-Null
    $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
    icacls.exe $folder /inheritance:r /grant:r "*${sid}:(OI)(CI)F" | Out-Null
    if($LASTEXITCODE){ throw 'Cannot restrict signing folder' }
    $secret = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
    ConvertTo-SecureString $secret -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $vault
    $secret = $null
}
try{
    $env:ORBITAL_FOUNDER_PASS = Get-Content -LiteralPath $vault | ConvertTo-SecureString | ConvertFrom-SecureString -AsPlainText
    if($CreateUploadKey){
        keytool -genkeypair -alias $alias -keystore $key -storetype PKCS12 -storepass:env ORBITAL_FOUNDER_PASS -keyalg RSA -keysize 3072 -validity 10950 -dname 'CN=Orbital Founder Test Upload'
        if($LASTEXITCODE){ throw 'Key creation failed' }
        keytool -exportcert -rfc -keystore $key -storepass:env ORBITAL_FOUNDER_PASS -alias $alias -file "$folder/upload-cert.pem"
        if($LASTEXITCODE){ throw 'Certificate export failed' }
    }
    if(!(Test-Path $source)){ throw "No release bundle at $source" }
    $zip = [IO.Compression.ZipFile]::OpenRead($source)
    try{
        if($zip.Entries.FullName -match '^META-INF/.*[.](RSA|DSA|EC|SF)$'){throw 'Already signed'}
        $reader = [IO.StreamReader]::new($zip.GetEntry('base/manifest/AndroidManifest.xml').Open())
        try{
            if(!$reader.ReadToEnd().Contains('com.orbital.peterson.foundertest')){throw 'Unexpected package'}
        }finally{ $reader.Dispose() }
    }finally{ $zip.Dispose() }
    $out = "$root/deploy/android/Orbital-Fundador-Testes-203.aab"
    if(Test-Path $out){ throw 'Archive the previous signed bundle first' }
    New-Item -ItemType Directory -Path "$root/deploy/android" -Force | Out-Null
    jarsigner -keystore $key -storepass:env ORBITAL_FOUNDER_PASS -sigalg SHA256withRSA -digestalg SHA-256 -signedjar $out $source $alias
    if($LASTEXITCODE){ throw 'Signing failed' }
    jarsigner -verify -strict -keystore $key -storepass:env ORBITAL_FOUNDER_PASS $out $alias
    if($LASTEXITCODE){ throw 'Verification failed' }
    $hash = Get-FileHash $out -Algorithm SHA256
    "$($hash.Hash)  $(Split-Path $out -Leaf)" | Set-Content "$out.sha256" -Encoding ascii
    $hash
}finally{
    Remove-Item Env:ORBITAL_FOUNDER_PASS -ErrorAction SilentlyContinue
}
