param(
    [Parameter(Mandatory=$true)]
    [string]$Archive
)

$ErrorActionPreference = "Stop"

$Root = Split-Path $PSScriptRoot -Parent

$Manifest = Get-Content (
    Join-Path $Root `
        "local-verified-release-1c7814f2\RELEASE-MANIFEST.json"
) -Raw | ConvertFrom-Json

if (-not (Test-Path $Archive -PathType Leaf)) {
    throw "Docker archive missing."
}

if (-not (Test-Path "$Archive.sha256")) {
    throw "Archive checksum file missing."
}

$ExpectedHash = (
    Get-Content "$Archive.sha256" -Raw
).Trim()

$ActualHash = (
    Get-FileHash $Archive -Algorithm SHA256
).Hash

if ($ExpectedHash -ne $ActualHash) {
    throw "Docker archive checksum mismatch."
}

Write-Host "ArchiveIntegrity: PASS"

# Prevent overwriting a different image using the same tag.

foreach ($Service in @(
    "backend","frontend","mysql","vector",
    "redis","antivirus","edge"
)) {

    $Record = $Manifest.Images.$Service

    $LocalTags = @(
        docker.exe image ls `
            --format "{{.Repository}}:{{.Tag}}"
    )

    if ($LASTEXITCODE -ne 0) {
        throw "Docker inventory failed."
    }

    if ($Record.Image -in $LocalTags) {

        $Raw = & docker.exe image inspect $Record.Image

        if ($LASTEXITCODE -ne 0) {
            throw "Existing image inspection failed."
        }

        $Info = $Raw | Out-String | ConvertFrom-Json

        if ($Info.Id -ne $Record.ImageId) {
            throw "Conflicting local image: $($Record.Image)"
        }
    }
}

& docker.exe load -i $Archive

if ($LASTEXITCODE -ne 0) {
    throw "Docker image import failed."
}

foreach ($Service in @(
    "backend","frontend","mysql","vector",
    "redis","antivirus","edge"
)) {

    $Record = $Manifest.Images.$Service

    $Raw = & docker.exe image inspect $Record.Image

    if ($LASTEXITCODE -ne 0) {
        throw "Imported image missing: $Service"
    }

    $Info = $Raw | Out-String | ConvertFrom-Json

    if ($Info.Id -ne $Record.ImageId) {
        throw "Imported image identity mismatch: $Service"
    }

    Write-Host "${Service}: VERIFIED"
}

Write-Host "DockerImageImport: PASS"
Write-Host "VerifiedImages: 7"
Write-Host "ContainersStarted: NO"
Write-Host "ProductionRelease: HOLD"