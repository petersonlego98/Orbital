param([Parameter(Mandatory)][string]$Serial,[string]$Sdk = "D:/Android/Sdk")
$ErrorActionPreference = "Stop"
$PSNativeCommandUseErrorActionPreference = $true
$out = "$PSScriptRoot/../../../build/founder-reconciliation"
New-Item -ItemType Directory -Force "$out/classes","$out/dex" | Out-Null
javac --release 8 -encoding UTF-8 -d "$out/classes" "$PSScriptRoot/billing/FounderReconciliation.java" "$PSScriptRoot/FounderReconciliationTest.java"
$main = "orbital.android.FounderReconciliationTest"
java -cp "$out/classes" $main
$files = (Get-ChildItem "$out/classes/orbital/android/FounderReconciliation*.class").FullName
& "$Sdk/build-tools/36.0.0/d8.bat" --lib "$Sdk/platforms/android-36/android.jar" --min-api 24 --output "$out/dex" @files
$remote = "/data/local/tmp/orbital-reconciliation-$([guid]::NewGuid().ToString('N')).dex"
try{
    adb -s $Serial push "$out/dex/classes.dex" $remote
    adb -s $Serial shell chmod 444 $remote
    adb -s $Serial shell dalvikvm -cp $remote $main
}finally{
    adb -s $Serial shell rm -f $remote
}
