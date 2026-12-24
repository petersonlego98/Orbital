param(
    [Parameter(Mandatory)][string] $Serial,
    [switch] $Review,
    [switch] $CheckServer,
    [string] $Adb = 'adb'
)
$ErrorActionPreference = 'Stop'
$pkg = 'com.orbital.peterson.foundertest'
$dir = (Resolve-Path "$PSScriptRoot/../../../android/build/preview-p10-auth").Path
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
    $events = Invoke-FounderAdb logcat -d --pid=$processId -s ReviewTest:I FounderTest:I FounderBilling:I AndroidRuntime:E
    if($events -match 'FATAL EXCEPTION'){ throw 'App crashed' }
    $events -join [Environment]::NewLine
}

function Start-FounderPreview([string]$enabled, [string]$step = ""){
    Invoke-FounderAdb shell am force-stop $pkg | Out-Null
    Start-Sleep -Seconds 2
    $extra = @()
    if($step){ $extra = @('--es','review',$step) }
    Invoke-FounderAdb shell am start -n "$pkg/orbital.android.AndroidLauncher" --ez founder $enabled @extra | Out-Null
    $dismissed = $false
    for($i = 0; $i -lt 30; $i++){
        Start-Sleep -Seconds 2
        $report = Get-FounderReport
        if($report -match 'ReviewTest: FAIL'){ throw $report }
        if($step -and $report -match "ReviewTest: PASS $step"){ return $report }
        if(!$step -and $report -match "opened enabled=$enabled"){ return $report }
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
$installMode = if([int](Invoke-FounderAdb shell getprop ro.build.version.sdk) -le 28){ '--no-streaming' }else{ '--streaming' }
$install = Invoke-FounderAdb install $installMode "$apk/android-debug.apk"
if(!($install -match '^Success')){ throw "Installation failed: $install" }
$install
try{
    $off = Start-FounderPreview 'false'
    if($off -match 'founderInterest|founderPreview'){ throw 'Opt-out ignored' }
    Save-FounderScreen 'off'
    if($Review){
        . "$PSScriptRoot/Review-Report.ps1"
        Test-ReviewPersistence
    }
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
    if($Review){
        $entries = Get-ReviewEntries $again
        $entries | Set-Content "$dir/review.properties" -Encoding utf8NoBOM
        $entries
        return
    }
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
    $billing | Set-Content "$dir/billing.log" -Encoding utf8NoBOM
    Save-FounderScreen 'billing'
    if($billing -notmatch 'FounderBilling: inventory=0' -or
       $billing -notmatch 'FounderBilling: catalog=' -or $billing -notmatch 'FounderBilling: (NO_SESSION|CATALOG_ERROR)'){
        throw 'Google Play query incomplete'
    }
    if($billing -match 'FounderBilling: CATALOG_ERROR'){ Write-Warning 'Play catalog unavailable. Only inventory and fail-closed behavior verified.' }
    elseif($billing -match 'FounderBilling: unfetched=3\b'){ Write-Warning 'PRODUCT_NOT_FOUND: check founder_test for com.orbital.peterson.foundertest in Play Console.' }
    elseif($billing -notmatch 'FounderBilling: catalog=0 found=1\b'){ Write-Warning 'No eligible Founder offer returned.' }
    if($CheckServer){
        . "$PSScriptRoot/Test-Unauthorized.ps1"
        Test-FounderUnauthorized
    }
    'PASS preview, inventory and blocked checkout'
    $again
}finally{
    Invoke-FounderAdb shell am force-stop $pkg
    Invoke-FounderAdb uninstall $pkg
}
