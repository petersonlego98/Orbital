param([Parameter(Mandatory)][string]$Serial,[string]$Sdk = "D:/Android/Sdk")
$ErrorActionPreference = "Stop"
$PSNativeCommandUseErrorActionPreference = $true
$out = "$PSScriptRoot/../../../build/founder-reconciliation"
New-Item -ItemType Directory -Force "$out/classes","$out/dex" | Out-Null
javac --release 8 -encoding UTF-8 -d "$out/classes" "$PSScriptRoot/billing/FounderReconciliation.java" "$PSScriptRoot/FounderReconciliationTest.java" "$PSScriptRoot/billing/FounderWatch.java" "$PSScriptRoot/FounderWatchTest.java"
$main = "orbital.android.FounderReconciliationTest"
java -cp "$out/classes" $main
javac --release 8 -encoding UTF-8 -d "$out/classes" "$PSScriptRoot/billing/FounderSession.java" "$PSScriptRoot/FounderSessionTest.java"
java -cp "$out/classes" orbital.android.FounderSessionTest
javac --release 8 -encoding UTF-8 -cp "$out/classes;$Sdk/platforms/android-36/android.jar" -d "$out/classes" "$PSScriptRoot/FounderWatchAndroid.java"
javac --release 8 -encoding UTF-8 -cp "$Sdk/platforms/android-36/android.jar" -d "$out/classes" "$PSScriptRoot/billing/FounderServer.java" "$PSScriptRoot/billing/FounderFailure.java" "$PSScriptRoot/FounderFailureAndroid.java"
$files = (Get-ChildItem "$out/classes/orbital/android/FounderReconciliation*.class","$out/classes/orbital/android/FounderWatch*.class","$out/classes/orbital/android/FounderFailure*.class","$out/classes/orbital/android/FounderServer*.class","$out/classes/orbital/android/FounderSession*.class").FullName
& "$Sdk/build-tools/36.0.0/d8.bat" --lib "$Sdk/platforms/android-36/android.jar" --min-api 24 --output "$out/dex" @files
$remote = "/data/local/tmp/orbital-reconciliation-$([guid]::NewGuid().ToString('N')).dex"
try{
    adb -s $Serial push "$out/dex/classes.dex" $remote
    adb -s $Serial shell chmod 444 $remote
    adb -s $Serial shell dalvikvm -cp $remote $main
    adb -s $Serial shell dalvikvm -cp $remote orbital.android.FounderSessionTest
    adb -s $Serial shell dalvikvm -cp $remote orbital.android.FounderFailureAndroid
    adb -s $Serial shell "CLASSPATH=$remote app_process /system/bin orbital.android.FounderWatchAndroid"
}finally{
    adb -s $Serial shell rm -f $remote
}
