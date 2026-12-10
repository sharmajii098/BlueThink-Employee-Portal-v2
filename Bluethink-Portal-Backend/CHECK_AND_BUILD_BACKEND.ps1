[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$src = Join-Path $root 'src\main\java'
if (-not (Test-Path $src)) { throw "Java source folder not found: $src" }

Write-Host 'Checking duplicate chat entity/repository source files...' -ForegroundColor Cyan
$checks = @(
  @{ Name = 'ChatConversation.java'; Expected = 1 },
  @{ Name = 'ChatMessage.java'; Expected = 1 },
  @{ Name = 'ChatConversationRepository.java'; Expected = 1 },
  @{ Name = 'ChatMessageRepository.java'; Expected = 1 }
)
$failed = $false
foreach ($check in $checks) {
  $found = @(Get-ChildItem -LiteralPath $src -Recurse -File -Filter $check.Name)
  if ($found.Count -ne $check.Expected) {
    $failed = $true
    Write-Host "FAIL: expected $($check.Expected) $($check.Name), found $($found.Count):" -ForegroundColor Red
    $found | ForEach-Object { Write-Host "  $($_.FullName)" }
  } else {
    Write-Host "OK: $($check.Name) ($($found.Count) copy)" -ForegroundColor Green
  }
}
if ($failed) {
  throw 'Duplicate chat sources detected. Do not overlay this ZIP on an old source tree. Back up the old folder, then extract this ZIP into a NEW folder and build there.'
}

Write-Host 'Checking required local tools...' -ForegroundColor Cyan
$java = Get-Command java -ErrorAction SilentlyContinue
if (-not $java) { throw 'Java was not found. Install JDK 17 or newer and reopen PowerShell.' }
java -version
$wrapper = Join-Path $root 'mvnw.cmd'
if (-not (Test-Path $wrapper)) { throw 'mvnw.cmd is missing from the backend folder.' }

Write-Host 'Running clean Maven test (this may download Maven/dependencies on first run)...' -ForegroundColor Cyan
Push-Location $root
try {
  & $wrapper clean test
  if ($LASTEXITCODE -ne 0) { throw "Maven clean test failed with exit code $LASTEXITCODE. Review the FIRST [ERROR] block above." }
} finally { Pop-Location }
Write-Host 'Backend clean test passed. To start it, run .\RUN_BACKEND_LOCAL.ps1' -ForegroundColor Green
