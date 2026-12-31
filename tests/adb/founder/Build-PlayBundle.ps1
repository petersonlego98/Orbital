param([ValidateRange(1,2100000000)][int]$VersionCode = 207)
$ErrorActionPreference = 'Stop'
Push-Location (Resolve-Path "$PSScriptRoot/../../..")
try{
    $probe = 'android/build-founder-play-207/probe'
    foreach($abi in 'arm64-v8a','x86_64'){
        $source = "android/build/intermediates/stripped_native_libs/release/stripReleaseDebugSymbols/out/lib/$abi"
        New-Item -ItemType Directory -Force "$probe/jni/$abi" | Out-Null
        foreach($lib in 'liborbital_eos.so','libc++_shared.so'){
            Copy-Item -LiteralPath "$source/$lib" -Destination "$probe/jni/$abi" -Force
        }
    }
    New-Item -ItemType Directory -Force "$probe/java","$probe/res/values" | Out-Null
    Copy-Item android/src/orbital "$probe/java" -Recurse -Force
    Copy-Item "$PSScriptRoot/billing/*.java" "$probe/java/orbital/android" -Force
    & "$PSScriptRoot/Write-ProbeConfig.ps1" "$probe/java/orbital/android"
    '<resources><string name="app_name">Orbital Testes</string></resources>' | Set-Content "$probe/res/values/founder.xml" -Encoding utf8NoBOM
    $launcher = "$probe/java/orbital/android/AndroidLauncher.java"
    $code = Get-Content $launcher -Raw
    $hook = 'gpgsService.startSilentSignIn();'
    if(([regex]::Matches($code,[regex]::Escape($hook))).Count -ne 1){ throw 'Check client load hook' }
    $code.Replace($hook,'runOnUiThread(() -> FounderBilling.open(AndroidLauncher.this));').Replace('super.onResume();','super.onResume(); FounderBilling.resume(this);').Replace('super.onDestroy();','FounderBilling.stop(this); super.onDestroy();') | Set-Content $launcher -Encoding utf8NoBOM
    ./gradlew.bat --project-cache-dir .gradle/founder-auth --offline --no-daemon --max-workers=1 -PfounderProbe -PorbitalServicesOff=true "-PfounderVersion=$VersionCode" -I "$PSScriptRoot/play-bundle.gradle" :android:bundleRelease -x :core:buildParticleSimdNative -x :desktop:buildVulkanNative
    if($LASTEXITCODE){ throw "Gradle failed ($LASTEXITCODE)" }
}finally{
    Pop-Location
}
