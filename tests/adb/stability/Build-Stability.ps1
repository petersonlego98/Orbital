param([switch]$ApkOnly)
$ErrorActionPreference = 'Stop'
Push-Location (Resolve-Path "$PSScriptRoot/../../..")
try{
    New-Item -ItemType Directory -Force android/build/stability-p9 | Out-Null
    $probe = 'android/build/stability-p9-probe'
    if(!(Test-Path android/build/funnel-prebuilt/x86_64/liborbital_eos.so)){ throw 'Missing x86_64 EOS binaries in android/build/funnel-prebuilt' }
    New-Item -ItemType Directory -Force $probe | Out-Null
    Copy-Item android/src/orbital $probe -Recurse -Force
    Copy-Item tests/adb/Stability*.java $probe -Force
    $launcher = "$probe/orbital/android/AndroidLauncher.java"
    $code = Get-Content $launcher -Raw
    $code = $code.Replace('protected boolean prepareAtlas(){', 'protected boolean prepareAtlas(){ if(AndroidLauncher.this.getIntent().getBooleanExtra("serialAtlas", false)) return false;')
    $upload = 'return orbital.graphics.StartupAtlas.Upload.allPages;'
    if(!$code.Contains($upload)){ throw 'Atlas upload hook not found' }
    $code = $code.Replace($upload, 'return orbital.graphics.StartupAtlas.Upload.valueOf(AndroidLauncher.this.getIntent().hasExtra("atlasMode") ? AndroidLauncher.this.getIntent().getStringExtra("atlasMode") : "allPages");')
    $create = 'protected void onCreate(Bundle savedInstanceState){'
    $load = 'Events.on(ClientLoadEvent.class, u -> {'
    if(!$code.Contains($create) -or !$code.Contains($load)){ throw 'Launcher hooks not found' }
    $code.Replace($create, $create + ' final long stabilityCreated = System.nanoTime(); orbital.graphics.g3d.MenuPreparation.groupedPasses = getIntent().getBooleanExtra("groupedMenu", false); orbital.graphics.g3d.MenuPreparation.warmMap = !getIntent().getBooleanExtra("coldMenu", false); if(getIntent().hasExtra("startup")) orbital.diagnostics.StartupTiming.start();').Replace($load, $load + ' if(getIntent().hasExtra("cycles")){ orbital.ui.dialogs.StabilityCheckpoint.run(AndroidLauncher.this, stabilityCreated); return; }') | Set-Content $launcher -Encoding utf8NoBOM
    $tasks = @(':android:assembleDebug')
    if(!$ApkOnly){ $tasks += ':tests:test' }
    ./gradlew.bat --project-cache-dir "$PSScriptRoot/../../../.gradle/stability-firstpage" --offline -PcoldScenes --no-daemon -I "$PSScriptRoot/stability.gradle" @tasks -x :core:buildParticleSimdNative -x :desktop:buildVulkanNative --continue
    if($LASTEXITCODE){ throw "Gradle failed ($LASTEXITCODE)" }
}finally{
    Pop-Location
}
