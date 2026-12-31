param([Parameter(Mandatory)][string]$Directory)
$ErrorActionPreference = 'Stop'
$project = $env:FOUNDER_TEST_PROJECT_REF
$audience = $env:FOUNDER_TEST_WEB_CLIENT_ID
if($project -cnotmatch '^[a-z0-9]{20}$' -or $audience -cnotmatch '^[a-z0-9-]+\.apps\.googleusercontent\.com$'){
    throw 'Set FOUNDER_TEST_PROJECT_REF and FOUNDER_TEST_WEB_CLIENT_ID for the isolated test project.'
}
@"
package orbital.android;

final class FounderProbeConfig{
    static final String project = "$project";
    static final String audience = "$audience";
}
"@ | Set-Content -LiteralPath (Join-Path $Directory 'FounderProbeConfig.java') -Encoding ascii
