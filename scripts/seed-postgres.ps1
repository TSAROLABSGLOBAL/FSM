param(
  [switch]$Force
)

$ErrorActionPreference = "Stop"

$Root = Resolve-Path (Join-Path $PSScriptRoot "..")
Set-Location $Root

Write-Host "==> Starting local PostgreSQL"
docker compose up -d postgres

Write-Host "==> Waiting for PostgreSQL health check"
for ($attempt = 1; $attempt -le 30; $attempt++) {
  $status = docker inspect -f "{{.State.Health.Status}}" wfm-integrated-postgres 2>$null
  if ($status -eq "healthy") {
    break
  }

  if ($attempt -eq 30) {
    throw "PostgreSQL did not become healthy. Check Docker Desktop and run: docker compose ps postgres"
  }

  Start-Sleep -Seconds 2
}

if ($Force) {
  $env:SEED_FORCE = "true"
  Write-Host "==> Force seed enabled: existing sample data will be reloaded"
} elseif (-not $env:SEED_FORCE) {
  $env:SEED_FORCE = "false"
}

if (-not $env:SEED_DATASET) {
  $env:SEED_DATASET = "All"
}

Write-Host "==> Applying Flyway migrations and loading sample data (SEED_DATASET=$($env:SEED_DATASET))"
docker compose --profile seed run --rm --build wfmbackend-seed

Write-Host ""
Write-Host "Database setup complete."
Write-Host "Default admin login: admin / Admin@2026!"
Write-Host "Default technician password: tech123"
