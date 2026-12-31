param(
    [Parameter(Mandatory)][string]$Before,
    [Parameter(Mandatory)][string]$Equipped,
    [Parameter(Mandatory)][string]$Removed,
    [Parameter(Mandatory)][int]$X,
    [Parameter(Mandatory)][int]$Y,
    [int]$Width = 120,
    [int]$Height = 60
)
# Use the same menu layout for all three frames. Ignore animated background pixels.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
function Measure-FounderColors([string]$Path) {
    $frame = [Drawing.Bitmap]::new((Resolve-Path -LiteralPath $Path).Path)
    try {
        $gold = 0
        $ice = 0
        for($i = $X; $i -lt $X + $Width; $i++){
            for($j = $Y; $j -lt $Y + $Height; $j++){
                $pixel = $frame.GetPixel($i,$j)
                if($pixel.R -ge 249 -and [Math]::Abs($pixel.G - 206) -le 6 -and [Math]::Abs($pixel.B - 119) -le 6){ $gold++ }
                if([Math]::Abs($pixel.R - 129) -le 6 -and [Math]::Abs($pixel.G - 236) -le 6 -and $pixel.B -ge 249){ $ice++ }
            }
        }
        [pscustomobject]@{ Frame = $Path; Gold = $gold; Ice = $ice }
    } finally {
        $frame.Dispose()
    }
}
$frames = foreach($path in $Before,$Equipped,$Removed){ Measure-FounderColors $path }
$frames
foreach($color in 'Gold','Ice'){
    $off = [Math]::Max($frames[0].$color,$frames[2].$color)
    if($frames[1].$color -lt 10 -or $off -gt $frames[1].$color * 0.1){
        throw "Unexpected $color coverage in the selected region"
    }
}
