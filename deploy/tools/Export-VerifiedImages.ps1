param(
    [string]$Archive = (
        Join-Path $env:USERPROFILE `
            "Desktop\BlueThink-Verified-Docker-Images.tar"
    )
)

$ErrorActionPreference = "Stop"

$Root = Split-Path $PSScriptRoot -Parent
$ManifestPath = Join-Path $Root `
    "local-verified-release-1c7814f2\RELEASE-MANIFEST.json"

$Manifest = Get-Content $ManifestPath -Raw |
    ConvertFrom-Json

if (Test-Path $Archive) {
    throw "Archive already exists. Choose a new output path."
}

if (Test-Path "$Archive.sha256") {
    throw "Checksum file already exists."
}

$Tags = @()

foreach ($Service in @(
    "backend","frontend","mysql","vector",
    "redis","antivirus","edge"
)) {

    $Record = $Manifest.Images.$Service

    $Raw = & docker.exe image inspect $Record.Image

    if ($LASTEXITCODE -ne 0) {
        throw "Image unavailable: $Service"
    }

    $Info = $Raw | Out-String | ConvertFrom-Json

    if ($Info.Id -ne $Record.ImageId) {
        throw "Image identity mismatch: $Service"
    }

    $Tags += $Record.Image

    Write-Host "${Service}: VERIFIED"
}

$Partial = "$Archive.partial"

if (Test-Path $Partial) {
    throw "Partial archive already exists."
}

& docker.exe save -o $Partial @Tags

if ($LASTEXITCODE -ne 0) {
    throw "Docker image export failed."
}

Move-Item $Partial $Archive

$Hash = (Get-FileHash $Archive -Algorithm SHA256).Hash

[IO.File]::WriteAllText(
    "$Archive.sha256",
    $Hash
)

Write-Host "DockerImageExport: PASS"
Write-Host "Archive: $Archive"
Write-Host "ArchiveSHA256: $Hash"
Write-Host "DatabaseVolumesIncluded: NO"
Write-Host "ProductionRelease: HOLD"