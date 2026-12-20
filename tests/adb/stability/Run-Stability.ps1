param(
    [Parameter(Mandatory)][string] $Serial,
    [ValidateRange(1,30)][int] $Cycles = 1,
    [switch] $Immediate,
    [string] $Adb = 'adb'
)
$ErrorActionPreference = 'Stop'
$pkg = 'com.orbital.peterson.stabilitytest'
$dir = (Resolve-Path "$PSScriptRoot/../../../android/build/stability-p9").Path
$apk = "$dir/../../build-stability-p9/outputs/apk/debug"
if((Get-Content "$apk/output-metadata.json" -Raw | ConvertFrom-Json).applicationId -ne $pkg){ throw 'Unexpected package' }
function Invoke-StabilityAdb {
    $output = & $Adb -s $Serial @args
    if($LASTEXITCODE){ throw "ADB failed: $args $output" }
    $output
}
if((Invoke-StabilityAdb shell getprop ro.product.cpu.abi).Trim() -ne 'x86_64'){ throw 'This test APK requires x86_64' }
if((Invoke-StabilityAdb shell pm list packages $pkg) -contains "package:$pkg"){ throw 'Existing test package found. Preserve it or uninstall it before running.' }
$folder = New-Item -ItemType Directory -Path "$dir/run-$(Get-Date -Format yyyyMMdd-HHmmss)"
$log = Join-Path $folder.FullName 'stability.log'
Write-Output $log
Invoke-StabilityAdb shell 'getprop ro.product.model; getprop ro.build.version.release; getprop ro.product.cpu.abi; wm size; dumpsys battery' | Set-Content "$folder/device.txt"
$mode = if([int](Invoke-StabilityAdb shell getprop ro.build.version.sdk) -le 28){ '--no-streaming' }else{ '--streaming' }
$installed = Invoke-StabilityAdb install $mode "$apk/android-debug.apk"
if(!($installed -match '^Success')){ throw "Install failed: $installed" }
try{
    Invoke-StabilityAdb shell am start -W -n "$pkg/orbital.android.AndroidLauncher" --ei cycles $Cycles --ez immediate $Immediate.IsPresent.ToString().ToLowerInvariant() | Tee-Object "$folder/start.txt"
    $appProcess = (Invoke-StabilityAdb shell pidof $pkg).Trim()
    $limit = (Get-Date).AddSeconds(120 + 115 * $Cycles)
    $dismissed = $false
    $tapped = $false
    $lines = [System.Collections.Generic.HashSet[string]]::new()
    do{
        Start-Sleep -Seconds $(if($tapped){ 8 }else{ 2 })
        if(!$tapped -and !$dismissed -and (Invoke-StabilityAdb shell dumpsys window | Select-String 'mCurrentFocus.*games.ui.signinflow.SignInActivity')){
            Invoke-StabilityAdb shell input keyevent KEYCODE_BACK
            $dismissed = $true
        }
        $events = Invoke-StabilityAdb logcat -t 3000 --pid=$appProcess | Where-Object { $_ -match 'OrbitalStability|AndroidRuntime|Failed to generate preview!' }
        foreach($line in $events){
            if($lines.Add($line)){
                Add-Content $log $line
                Write-Output $line
            }
        }
        if($events -match 'FATAL EXCEPTION|OrbitalStability: FAIL|Failed to generate preview!'){ throw 'Benchmark failed' }
        if($events -match 'OrbitalStability: PASS '){ return }
        if($events -match 'thermal=[4-6]$'){ throw 'Thermal status critical' }
        if((Invoke-StabilityAdb shell pidof $pkg) -ne $appProcess){ throw 'Process changed' }
        if(!$tapped -and ($events -match 'loadedMs=')){
            Start-Sleep -Seconds 2
            if(!(Invoke-StabilityAdb shell dumpsys window | Select-String "mCurrentFocus.*$pkg")){ throw 'Test app not focused' }
            if(!($events -match 'begin=')){
                $size = (Invoke-StabilityAdb shell wm size | Select-Object -Last 1)
                if($size -notmatch '(\d+)x(\d+)'){ throw 'Cannot read screen size' }
                $width = [Math]::Max([int]$Matches[1],[int]$Matches[2])
                $height = [Math]::Min([int]$Matches[1],[int]$Matches[2])
                Invoke-StabilityAdb shell input tap ([int]($width / 2)) ([int]($height * 0.74))
            }
            $tapped = $true
        }
    }while((Get-Date) -lt $limit)
    throw 'Benchmark timed out'
}finally{
    Invoke-StabilityAdb shell am force-stop $pkg
    Invoke-StabilityAdb uninstall $pkg
}
