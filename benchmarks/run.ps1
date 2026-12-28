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
    [string]$McVersion = '1.21.11',
    [int]$PortBase = 26000
)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

$paperUrl121 = 'https://fill-data.papermc.io/v1/objects/2b1e11c038d4ea44d7932c3bbd00c41b120f7e5b7824dd008fdc4dd18e5e8db1/paper-1.21.11-133.jar'
$paperSha121 = '2b1e11c038d4ea44d7932c3bbd00c41b120f7e5b7824dd008fdc4dd18e5e8db1'
$paperUrl2641 = 'https://fill-data.papermc.io/v1/objects/ba670a4a7c901911a4c54a5ac234c20428db3ea5c50bacb11ca2c5d614f12d5f/paper-26.4.1-93.jar'
$paperSha2641 = 'ba670a4a7c901911a4c54a5ac234c20428db3ea5c50bacb11ca2c5d614f12d5f'

if ($McVersion -eq '26.4.1') {
    $paperUrl = $paperUrl2641
    $paperSha256 = $paperSha2641
    $defaultPaperName = 'paper-26.4.1-93.jar'
    $paperLabel = 'Paper 26.4.1 build 93'
} elseif ($McVersion -eq '1.21.11') {
    $paperUrl = $paperUrl121
    $paperSha256 = $paperSha121
    $defaultPaperName = 'paper-1.21.11-133.jar'
    $paperLabel = 'Paper 1.21.11 build 133'
} elseif ([string]::IsNullOrWhiteSpace($PaperJar)) {
    throw "Unsupported McVersion '$McVersion': pass -PaperJar explicitly or use 1.21.11 or 26.4.1"
}

if (-not (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'node_modules\minecraft-protocol\package.json'))) {
    npm ci --no-audit --no-fund --silent | Out-Host
    if ($LASTEXITCODE -ne 0) { throw 'npm ci failed' }
}
if ($McVersion -like '26.*' -and -not (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'protocol-26\node_modules\@wp2508\minecraft-protocol\package.json'))) {
    Push-Location -LiteralPath (Join-Path $PSScriptRoot 'protocol-26')
    try {
        npm ci --no-audit --no-fund --silent | Out-Host
        if ($LASTEXITCODE -ne 0) { throw 'npm ci failed for protocol-26' }
    } finally {
        Pop-Location
    }
}

if ([string]::IsNullOrWhiteSpace($PaperJar)) {
    $cacheDir = Join-Path $env:TEMP 'aegis-benchmark-cache'
    New-Item -ItemType Directory -Force -Path $cacheDir | Out-Null
    $PaperJar = Join-Path $cacheDir $defaultPaperName
    if (-not (Test-Path -LiteralPath $PaperJar)) {
        Write-Host "Downloading pinned $paperLabel to $PaperJar"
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
    "--port-base=$PortBase",
    "--mc-version=$McVersion"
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
