# Use only the temporary debug installation created by Run-Founder.
function Test-FounderUnauthorized {
    Invoke-FounderAdb shell am force-stop $pkg | Out-Null
    Invoke-FounderAdb shell am start -n "$pkg/orbital.android.AndroidLauncher" --ez founder false --ez billing true --ez rejectProbe true | Out-Null
    for($i = 0; $i -lt 35; $i++){
        Start-Sleep -Seconds 2
        $report = Get-FounderReport
        if($report -match 'FounderBilling: (READY|LAUNCH|VERIFIED)'){ throw 'Invalid credential accepted' }
        if($report -match 'FounderBilling: AUTH_401'){
            $report | Set-Content "$dir/unauthorized.log"
            'PASS Android to Supabase, invalid ID rejected (401)'
            return
        }
        if($report -match 'FounderBilling: (VERIFY_ERROR|CATALOG_ERROR|NO_SESSION|INVENTORY_ERROR|UNAVAILABLE)'){ break }
    }
    throw "Expected AUTH_401. $report"
}
