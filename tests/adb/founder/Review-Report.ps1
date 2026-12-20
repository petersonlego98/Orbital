function Get-ReviewEntries([string]$report){
    foreach($line in $report -split '\r?\n'){
        if($line -match '(?:ReviewTest|FounderTest): (?:PASS \w+ |opened enabled=true )?([\w.]+ = [\w]+)$'){
            $Matches[1]
        }
    }
}

function Test-ReviewPersistence {
    $created = Start-FounderPreview 'true' 'create'
    $restored = Start-FounderPreview 'true' 'reload'
    $before = Get-ReviewEntries $created
    $after = Get-ReviewEntries $restored
    foreach($event in 'contractAccepted','contractCompleted','contractClaimed','routeRepeated','sent','delivered'){
        $entry = @($before -match "^[a-z]+\.$event = [0-9]+$")
        if($entry.Count -ne 1 -or $after -notcontains $entry[0]){
            throw "Missing or changed milestone: $event"
        }
    }
    if(!($after -match '^reviewStart = ')){ throw 'Missing observation baseline' }
    'PASS contract, route, balances and restart'
}
