param(
    [Parameter(Mandatory)][string]$ArcJar,
    [Parameter(Mandatory)][string]$D8,
    [string]$Classes = "core/build/classes/java/main"
)
$ErrorActionPreference = "Stop"
if ((adb -d shell getprop ro.product.model).Trim() -ne "moto g34 5G") { throw "Expected USB Moto G34 5G" }
$apk = (adb -d shell pm path com.orbital.peterson | Select-Object -First 1) -replace '^package:', ''
if ($apk -notmatch '^/data/app/[a-zA-Z0-9_~.=/+-]+/base\.apk$') { throw "Invalid APK path" }
$out = New-Item -ItemType Directory -Path "build/p10-parity" -Force
javac --release 11 -cp "$Classes;$ArcJar" -d $out.FullName "$PSScriptRoot/FounderParity.java"
if ($LASTEXITCODE) { throw "javac failed" }
& $D8 --min-api 32 --output $out.FullName (Get-ChildItem -Path $out.FullName -Filter 'FounderParity*.class').FullName
if ($LASTEXITCODE) { throw "D8 failed" }
$remote = "/data/local/tmp/p10parity-$PID.dex"
try {
    adb -d push "$($out.FullName)/classes.dex" $remote
    if ($LASTEXITCODE) { throw "Upload failed" }
    $result = adb -d shell "chmod 444 $remote && CLASSPATH=${remote}:$apk app_process /system/bin FounderParity"
    $result
    if ($LASTEXITCODE -or $result -notcontains 'PASS parity and visibility') { throw "Parity failed" }
} finally {
    adb -d shell rm -f $remote
}
