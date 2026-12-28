param(
    [int]$Rounds = 3,
    [string]$AegisJar = '',
    [string]$PaperJar = '',
    [string]$Java = '',
    [string]$LpxJar = '',
    [string]$LpxConfig = '',
    [string]$LpxSha256 = '',
    [string]$OutDir = '',
    [string]$WorkDir = '',
    [string]$Scenarios = '',
    [string]$Labels = '',
    [int]$PortBase = 26000
)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

$paperUrl = 'https://fill-data.papermc.io/v1/objects/2b1e11c038d4ea44d7932c3bbd00c41b120f7e5b7824dd008fdc4dd18e5e8db1/paper-1.21.11-133.jar'
$paperSha256 = '2b1e11c038d4ea44d7932c3bbd00c41b120f7e5b7824dd008fdc4dd18e5e8db1'

if (-not (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'node_modules\minecraft-protocol\package.json'))) {
    npm ci --no-audit --no-fund --silent | Out-Host
    if ($LASTEXITCODE -ne 0) { throw 'npm ci failed' }
}

if ([string]::IsNullOrWhiteSpace($PaperJar)) {
    $cacheDir = Join-Path $env:TEMP 'aegis-benchmark-cache'
    New-Item -ItemType Directory -Force -Path $cacheDir | Out-Null
    $PaperJar = Join-Path $cacheDir 'paper-1.21.11-133.jar'
    if (-not (Test-Path -LiteralPath $PaperJar)) {
        Write-Host "Downloading pinned Paper 1.21.11 build 133 to $PaperJar"
        & curl.exe -L --fail --silent --show-error --retry 3 --retry-delay 2 --max-time 900 -o $PaperJar $paperUrl
        if ($LASTEXITCODE -ne 0) { throw 'Paper download failed' }
    }
    $actualPaperSha = (Get-FileHash -Algorithm SHA256 -LiteralPath $PaperJar).Hash.ToLowerInvariant()
    if ($actualPaperSha -ne $paperSha256) {
        throw "Paper SHA-256 mismatch: expected $paperSha256 but got $actualPaperSha"
    }
}
if (-not (Test-Path -LiteralPath $PaperJar)) { throw "Paper jar not found: $PaperJar" }

if ([string]::IsNullOrWhiteSpace($AegisJar)) {
    $candidate = Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot '..\dist') -Filter 'AegisPacketShield-*.jar' |
        Sort-Object Name -Descending | Select-Object -First 1
    if (-not $candidate) { throw 'No dist/AegisPacketShield-*.jar found; pass -AegisJar' }
    $AegisJar = $candidate.FullName
}
if (-not (Test-Path -LiteralPath $AegisJar)) { throw "Aegis jar not found: $AegisJar" }

if ([string]::IsNullOrWhiteSpace($Java)) {
    $Java = if ($env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
        Join-Path $env:JAVA_HOME 'bin\java.exe'
    } else { 'java' }
}
if ([string]::IsNullOrWhiteSpace($OutDir)) { $OutDir = Join-Path $PSScriptRoot 'results\latest' }
if ([string]::IsNullOrWhiteSpace($WorkDir)) { $WorkDir = Join-Path $PSScriptRoot 'work' }

$nodeArgs = @(
    (Join-Path $PSScriptRoot 'run-benchmark.js'),
    "--paper=$PaperJar",
    "--aegis=$AegisJar",
    "--java=$Java",
    "--rounds=$Rounds",
    "--out=$OutDir",
    "--work=$WorkDir",
    "--port-base=$PortBase"
)
if (-not [string]::IsNullOrWhiteSpace($Scenarios)) { $nodeArgs += "--scenarios=$Scenarios" }
if (-not [string]::IsNullOrWhiteSpace($Labels)) { $nodeArgs += "--labels=$Labels" }
if (-not [string]::IsNullOrWhiteSpace($LpxJar)) {
    if (-not (Test-Path -LiteralPath $LpxJar)) { throw "LPX jar not found: $LpxJar" }
    $nodeArgs += "--lpx-jar=$((Resolve-Path -LiteralPath $LpxJar).Path)"
    if (-not [string]::IsNullOrWhiteSpace($LpxConfig)) {
        if (-not (Test-Path -LiteralPath $LpxConfig)) { throw "LPX config overlay not found: $LpxConfig" }
        $nodeArgs += "--lpx-config=$((Resolve-Path -LiteralPath $LpxConfig).Path)"
    }
    if (-not [string]::IsNullOrWhiteSpace($LpxSha256)) { $nodeArgs += "--lpx-sha256=$LpxSha256" }
}

Write-Host "Benchmark inputs:"
Write-Host "  Paper: $PaperJar"
Write-Host "  Aegis: $AegisJar"
Write-Host "  Java:  $Java"
Write-Host "  Out:   $OutDir"
Write-Host "  Work:  $WorkDir"

& node @nodeArgs
exit $LASTEXITCODE
