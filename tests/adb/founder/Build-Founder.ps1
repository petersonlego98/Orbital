param([switch]$Online, [switch]$Review)
$ErrorActionPreference = 'Stop'
Push-Location (Resolve-Path "$PSScriptRoot/../../..")
try{
    $probe = 'android/build/founder-probe'
    if(!(Test-Path android/build/funnel-prebuilt/x86_64/liborbital_eos.so)){ throw 'Missing x86_64 EOS binaries in android/build/funnel-prebuilt' }
    New-Item -ItemType Directory -Force $probe | Out-Null
    Copy-Item android/src/orbital $probe -Recurse -Force
    Copy-Item tests/adb/FounderCheckpoint.java,tests/adb/StabilityWorld.java,tests/adb/ReviewCheckpoint.java $probe -Force
    Copy-Item tests/adb/founder/billing/*.java $probe -Force
    & "$PSScriptRoot/Write-ProbeConfig.ps1" "$probe"
    # Fixed negative case in the debug probe only. No custom URLs or credentials from intents.
    $billing = "$probe/FounderBilling.java"
    $source = Get-Content $billing -Raw
    $hook = 'current = new FounderBilling(app);'
    if(!$source.Contains($hook)){ throw 'Missing founder probe hook' }
    $source.Replace($hook, $hook + ' if(app.getIntent().getBooleanExtra("rejectProbe", false)) current.idToken = "invalid-test-token";') | Set-Content $billing -Encoding utf8NoBOM
    $launcher = "$probe/orbital/android/AndroidLauncher.java"
    $code = Get-Content $launcher -Raw
    $load = 'Events.on(ClientLoadEvent.class, u -> {'
    if(!$code.Contains($load)){ throw 'Launcher hooks not found' }
    $code = $code.Replace('super.onResume();', 'super.onResume(); FounderBilling.resume(this);').Replace('super.onDestroy();','FounderBilling.stop(this); super.onDestroy();')
    $code.Replace($load, $load + ' if(getIntent().hasExtra("founder")){ orbital.ui.dialogs.FounderCheckpoint.run(AndroidLauncher.this); return; }') | Set-Content $launcher -Encoding utf8NoBOM
    $flags = @()
    if($Review){ $flags += '-Pweek13' }
    if(!$Online){ $flags += '--offline' }
    ./gradlew.bat @flags --project-cache-dir .gradle/founder-auth -PfounderProbe --no-daemon -I "$PSScriptRoot/../stability/stability.gradle" :tests:test :android:assembleDebug -x :core:buildParticleSimdNative -x :desktop:buildVulkanNative --continue
    if($LASTEXITCODE){ throw "Gradle failed ($LASTEXITCODE)" }
}finally{
    Pop-Location
}
