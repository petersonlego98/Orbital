param(
    [Parameter(Mandatory)][string] $Serial,
    [ValidateRange(1,30)][int] $Cycles = 1,
    [switch] $Immediate,
    [switch] $MenuMap,
    [switch] $ColdMenu,
    [switch] $GroupedMenu,
    [switch] $SerialAtlas,
    [switch] $ArcUpload,
    [ValidateSet("firstPage","largePages","allPages")][string] $AtlasRows = "allPages",
    [ValidateSet("off","compat","accelerated")][string] $Startup = "off",
    [ValidateSet("normal","early","partial")][string] $Launch = "normal",
    [string] $Adb = 'adb'
)
$ErrorActionPreference = 'Stop'
if($Startup -ne "off" -and ($MenuMap -or $Immediate -or $Launch -ne "normal" -or $Cycles -ne 1)){ throw "Startup runs separately" }
if($MenuMap -and ($Immediate -or $Launch -ne "normal" -or $Cycles -ne 1)){ throw "MenuMap runs a separate single cycle" }
if($Immediate -and $Launch -ne "normal"){ throw "Choose either immediate map or direct launch" }
if($PSBoundParameters.ContainsKey('AtlasRows') -and ($SerialAtlas -or $ArcUpload)){ throw 'AtlasRows requires prefetch and cannot be combined with ArcUpload' }
$atlasMode = if($ArcUpload){ 'arc' }else{ $AtlasRows }
if($GroupedMenu -and (!$MenuMap -or $ColdMenu)){ throw 'GroupedMenu requires MenuMap without ColdMenu' }
$pkg = 'com.orbital.peterson.stabilitytest'
$dir = (Resolve-Path "$PSScriptRoot/../../../android/build/stability-p9").Path
$apk = "$dir/../../build-stability-p9-menu-passes/outputs/apk/debug"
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
    $extra = @()
    if($Startup -ne "off"){ $extra = @("--ez", "startup", ($Startup -eq "accelerated").ToString().ToLowerInvariant()) }
    Invoke-StabilityAdb shell am start -n "$pkg/orbital.android.AndroidLauncher" --ei cycles $Cycles --es requested '$(cut -d " " -f 1 /proc/uptime)' @extra --es atlasMode $atlasMode --ez serialAtlas $SerialAtlas.IsPresent.ToString().ToLowerInvariant() --ez groupedMenu $GroupedMenu.IsPresent.ToString().ToLowerInvariant() --ez coldMenu $ColdMenu.IsPresent.ToString().ToLowerInvariant() --ez menuMap $MenuMap.IsPresent.ToString().ToLowerInvariant() --es launch $Launch --ez immediate $Immediate.IsPresent.ToString().ToLowerInvariant() | Tee-Object "$folder/start.txt"
    $startLimit = (Get-Date).AddSeconds(20)
    do{
        Start-Sleep -Milliseconds 250
        $appProcess = ((& $Adb -s $Serial shell pidof $pkg) -join '').Trim()
    }while(!$appProcess -and (Get-Date) -lt $startLimit)
    if($appProcess -notmatch '^\d+$'){ throw "Test process did not start within 20 seconds" }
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
        $events = Invoke-StabilityAdb logcat -t 3000 --pid=$appProcess | Where-Object { $_ -match 'OrbitalStability|AndroidRuntime|Failed to generate preview!|GC freed|WaitForGcToComplete' }
        foreach($line in $events){
            if($lines.Add($line)){
                Add-Content $log $line
                Write-Output $line
            }
        }
        if($events -match 'FATAL EXCEPTION|OrbitalStability: FAIL|Failed to generate preview!'){ throw 'Benchmark failed' }
        if($events -match 'OrbitalStability: PASS '){
            if($Startup -ne "off" -and !($events -match 'startupMs=\d+ .*welcome=true')){
                throw "First welcome frame missing"
            }
            return
        }
        if($events -match 'thermal=[4-6]$'){ throw 'Thermal status critical' }
        if(((& $Adb -s $Serial shell pidof $pkg) -join '').Trim() -ne $appProcess){
            $crash = & $Adb -s $Serial logcat -b crash -d -t 500
            $report = $crash | Select-String "pid: $appProcess,.*$([regex]::Escape($pkg))" | Select-Object -Last 1
            if($report -and $report.Line -match '^\S+\s+\S+\s+(\d+)\s+'){
                $writerId = $Matches[1]
                $crash | Select-String "^\S+\s+\S+\s+$writerId\s+" | ForEach-Object { $_.Line } | Set-Content "$folder/native-crash.log"
            }
            throw 'Test process exited or changed'
        }
        if($Startup -eq "off" -and !$tapped -and ($events -match 'loadedMs=')){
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
