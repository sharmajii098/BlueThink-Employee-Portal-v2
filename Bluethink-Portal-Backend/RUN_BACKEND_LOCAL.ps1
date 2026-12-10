# BluethinkPortal local backend launcher
# Creates a stable JWT secret once in the current Windows user's environment,
# then starts Spring Boot with that secret. Do not commit or share the secret.
$ErrorActionPreference = "Stop"

$existingSecret = [Environment]::GetEnvironmentVariable("JWT_SECRET", "User")
if ([string]::IsNullOrWhiteSpace($existingSecret)) {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    }
    finally {
        $rng.Dispose()
    }

    $existingSecret = [Convert]::ToBase64String($bytes)
    [Environment]::SetEnvironmentVariable("JWT_SECRET", $existingSecret, "User")
    Write-Host "Created and saved a stable JWT_SECRET for your Windows user." -ForegroundColor Green
} else {
    Write-Host "Using the existing stable JWT_SECRET from your Windows user environment." -ForegroundColor Green
}

# Make the persisted value available to this process and Maven's child process.
$env:JWT_SECRET = $existingSecret

# V26.8: Explicit local-development Docker MySQL runs on 127.0.0.1:3307.
# The backend's independent-MySQL default remains 3306 for existing setups.
# Only use generated local credentials when DB_URL has not been set externally.
$localEnvPath = Join-Path $PSScriptRoot '.env'
if ([string]::IsNullOrWhiteSpace($env:DB_URL) -and (Test-Path -LiteralPath $localEnvPath)) {
    $localConfig = @{}
    foreach ($line in (Get-Content -LiteralPath $localEnvPath)) {
        $line = $line.Trim()
        if ([string]::IsNullOrWhiteSpace($line) -or $line.StartsWith('#')) { continue }
        if ($line -match '^([A-Z_]+)=(.*)$') {
            if ($localConfig.ContainsKey($Matches[1])) { throw 'Duplicate local development variable' }
            $localConfig[$Matches[1]] = $Matches[2]
        }
    }
    if ($localConfig['BLUETHINK_DEV_MYSQL_USER'] -and $localConfig['BLUETHINK_DEV_MYSQL_PASSWORD']) {
        $env:DB_URL = 'jdbc:mysql://127.0.0.1:3307/employees_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
        $env:DB_USERNAME = $localConfig['BLUETHINK_DEV_MYSQL_USER']
        $env:DB_PASSWORD = $localConfig['BLUETHINK_DEV_MYSQL_PASSWORD']
        Write-Host 'Using generated local-development database on 127.0.0.1:3307.' -ForegroundColor Cyan
    }
}

Set-Location $PSScriptRoot
if (Test-Path ".\mvnw.cmd") {
    # Clean old compiled classes first; this prevents stale duplicate repository beans.
    .\mvnw.cmd clean spring-boot:run
} elseif (Get-Command mvn -ErrorAction SilentlyContinue) {
    mvn clean spring-boot:run
} else {
    throw "Maven wrapper mvnw.cmd and system Maven were not found in $PSScriptRoot."
}
