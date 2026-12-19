param(
    [Parameter(Mandatory)][string] $Serial,
    [string] $Adb = 'adb'
)
$ErrorActionPreference = 'Stop'
$pkg = 'com.orbital.peterson.foundertest'
$dir = (Resolve-Path "$PSScriptRoot/../../../android/build/preview-p10").Path
$apk = "$dir/outputs/apk/debug"
if((Get-Content "$apk/output-metadata.json" -Raw | ConvertFrom-Json).applicationId -ne $pkg){ throw 'Unexpected package' }

function Invoke-FounderAdb {
    $output = & $Adb -s $Serial @args
    if($LASTEXITCODE){ throw "ADB failed: $args $output" }
    $output
}

function Invoke-FounderTap([int]$x, [int]$y){
    if(!(Invoke-FounderAdb shell dumpsys window | Select-String "mCurrentFocus.*$pkg")){
        throw 'Test app is not focused'
    }
    Invoke-FounderAdb shell input tap $x $y | Out-Null
    Start-Sleep -Seconds 2
}

function Get-FounderReport {
    $processId = & $Adb -s $Serial shell pidof $pkg
    if(!$processId){ return '' }
    $processId = $processId.Trim()
    $events = Invoke-FounderAdb logcat -d --pid=$processId -s FounderTest:I FounderBilling:I AndroidRuntime:E
    if($events -match 'FATAL EXCEPTION'){ throw 'App crashed' }
    $events -join [Environment]::NewLine
}

function Start-FounderPreview([string]$enabled){
    Invoke-FounderAdb shell am force-stop $pkg | Out-Null
    Start-Sleep -Seconds 2
    Invoke-FounderAdb shell am start -n "$pkg/orbital.android.AndroidLauncher" --ez founder $enabled | Out-Null
    $dismissed = $false
    for($i = 0; $i -lt 30; $i++){
        Start-Sleep -Seconds 2
        $report = Get-FounderReport
        if($report -match "opened enabled=$enabled"){ return $report }
        if(!$dismissed -and (Invoke-FounderAdb shell dumpsys window | Select-String 'mCurrentFocus.*games.ui.signinflow.SignInActivity')){
            Invoke-FounderAdb shell input keyevent KEYCODE_BACK | Out-Null
            $dismissed = $true
        }
        if($i -eq 9){ Invoke-FounderTap 800 668 }
    }
    throw 'Preview did not open'
}

function Save-FounderScreen([string]$name){
    if(!(Invoke-FounderAdb shell dumpsys window | Select-String "mCurrentFocus.*$pkg")){ throw 'Unexpected focus' }
    & $Adb -s $Serial exec-out screencap -p > "$dir/$name.png"
    if($LASTEXITCODE){ throw 'Screenshot failed' }
}

if($PSVersionTable.PSVersion -lt [version]'7.4'){ throw 'Binary screenshots require PowerShell 7.4+' }
if((Invoke-FounderAdb shell getprop ro.product.cpu.abi).Trim() -ne 'x86_64' -or
    (Invoke-FounderAdb shell wm size | Select-Object -Last 1) -notmatch '1600x900$'){ throw 'Expected x86_64, 1600x900 at default UI scale' }
if(Invoke-FounderAdb shell pm list packages $pkg){ throw 'Existing test installation' }
Invoke-FounderAdb install --streaming "$apk/android-debug.apk"
try{
    $off = Start-FounderPreview 'false'
    if($off -match 'founderInterest|founderPreview'){ throw 'Opt-out ignored' }
    Save-FounderScreen 'off'
    $on = Start-FounderPreview 'true'
    if($on -notmatch 'founderPreview =' -or $on -match 'founderInterest ='){ throw 'Unexpected first report' }
    Save-FounderScreen 'on'
    Invoke-FounderTap 800 570
    Save-FounderScreen 'thanks'
    Invoke-FounderTap 800 860
    $closed = Get-FounderReport
    if($closed -notmatch 'founderInterest = (\d+)'){ throw 'Missing feedback' }
    $stamp = $Matches[1]
    $again = Start-FounderPreview 'true'
    if($again -notmatch "founderInterest = $stamp"){ throw 'Feedback not preserved' }
    Save-FounderScreen 'reopened'
    Invoke-FounderAdb shell am force-stop $pkg | Out-Null
    Start-Sleep -Seconds 2
    Invoke-FounderAdb shell am start -n "$pkg/orbital.android.AndroidLauncher" --ez founder false --ez billing true | Out-Null
    for($i = 0; $i -lt 30; $i++){
        Start-Sleep -Seconds 2
        $billing = Get-FounderReport
        if($billing -match 'FounderBilling: (LAUNCH|VERIFIED|READY)'){ throw 'Unexpected purchase access' }
        if($billing -match 'FounderBilling: (NO_SESSION|UNAVAILABLE|DISCONNECTED|INVENTORY_ERROR|CATALOG_ERROR)'){ break }
    }
    $billing
    Save-FounderScreen 'billing'
    if($billing -notmatch 'FounderBilling: inventory=0' -or
       $billing -notmatch 'FounderBilling: catalog=' -or $billing -notmatch 'FounderBilling: (NO_SESSION|CATALOG_ERROR)'){
        throw 'Google Play query incomplete'
    }
    if($billing -match 'FounderBilling: CATALOG_ERROR'){ Write-Warning 'Play catalog unavailable. Only inventory and fail-closed behavior verified.' }
    'PASS preview, inventory and blocked checkout'
    $again
}finally{
    Invoke-FounderAdb shell am force-stop $pkg
    Invoke-FounderAdb uninstall $pkg
}
