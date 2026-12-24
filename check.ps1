param([string]$Message = "checkpoint")
Set-Location $PSScriptRoot

function Run($name, [scriptblock]$cmd) {
  Write-Host "`n=== $name ===" -ForegroundColor Cyan
  $global:LASTEXITCODE = 0
  & $cmd
  if ($LASTEXITCODE -ne 0) { Write-Host "FAILED at: $name" -ForegroundColor Red; exit 1 }
}

Run "Docker" { docker info --format "{{.ServerVersion}}" }
if (-not (Test-Path "backend\mvnw.cmd")) {
  Run "Maven Wrapper" { docker run --rm -v "$PSScriptRoot\backend:/app" -w /app maven:3.9-eclipse-temurin-21 mvn -N wrapper:wrapper }
}
Run "MySQL and Redis" { docker compose down --remove-orphans; docker compose up -d --wait mysql redis }
Run "Backend tests" { Push-Location backend; .\mvnw.cmd -q test; $c = $LASTEXITCODE; Pop-Location; $global:LASTEXITCODE = $c }
Run "Frontend build" { Push-Location frontend; npm install; if ($LASTEXITCODE -eq 0) { npm run build }; $c = $LASTEXITCODE; Pop-Location; $global:LASTEXITCODE = $c }
Run "Start app" { docker compose up --build -d }

Write-Host "`n=== Health check ===" -ForegroundColor Cyan
$ok = $false
foreach ($i in 1..45) {
  try { if ((Invoke-RestMethod "http://localhost:8080/api/health" -TimeoutSec 3).status -eq "ok") { $ok = $true; break } } catch {}
  Start-Sleep 2
}
if (-not $ok) { docker compose logs --tail 40; Write-Host "FAILED at: health check" -ForegroundColor Red; exit 1 }

if (-not (Test-Path ".git")) { git init; git branch -M main }
git add -A
if (git diff --cached --name-only | Where-Object { $_ -match '(^|/)\.env$' }) { Write-Host "FAILED: .env is staged" -ForegroundColor Red; exit 1 }
git diff --cached --quiet
if ($LASTEXITCODE -ne 0) { git commit -m $Message }
Write-Host "`nALL CHECKS PASSED" -ForegroundColor Green
