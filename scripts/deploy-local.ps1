<#
.SYNOPSIS
    Builds loan-portal and runs it with PostgreSQL on the local Docker engine (Rancher Desktop), using compose.yaml.

.DESCRIPTION
    1. Checks that Docker is running.
    2. Builds the jar with the Maven wrapper (with tests, unless -SkipTests).
    3. Builds the image and starts PostgreSQL and the app with docker compose, waiting for PostgreSQL to be healthy.
    4. Smoke test: waits until the app answers and can read from the database.

    POSTGRES_PASSWORD must be set in the environment or in the git-ignored .env file (see .env.example).

.PARAMETER SkipTests
    Build the jar without running the tests.

.EXAMPLE
    .\scripts\deploy-local.ps1

.EXAMPLE
    .\scripts\deploy-local.ps1 -SkipTests
#>
[CmdletBinding()]
param(
    [switch]$SkipTests
)

# Native commands report failure through $LASTEXITCODE; each one is checked below.
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    Write-Host '==> Checking Docker' -ForegroundColor Cyan
    docker version --format 'Docker engine {{.Server.Version}}'
    if ($LASTEXITCODE -ne 0) {
        throw 'Docker is not reachable. Start Rancher Desktop (container engine: dockerd (moby)) and try again.'
    }

    Write-Host '==> Building the jar' -ForegroundColor Cyan
    $mavenArgs = @('-B', 'clean', 'package')
    if ($SkipTests) { $mavenArgs += '-DskipTests' }
    & .\mvnw.cmd @mavenArgs
    if ($LASTEXITCODE -ne 0) { throw 'The Maven build failed.' }

    Write-Host '==> Building the image and starting PostgreSQL and the app' -ForegroundColor Cyan
    docker compose up --detach --build --wait
    if ($LASTEXITCODE -ne 0) { throw 'docker compose up failed. See: docker compose logs' }

    $appPort = if ($env:APP_PORT) { $env:APP_PORT } else { '8080' }
    $baseUrl = "http://localhost:$appPort"
    Write-Host "==> Waiting for the app at $baseUrl" -ForegroundColor Cyan
    # Listing loan applications reads from PostgreSQL, so a 200 shows the app and the database both work.
    $deadline = (Get-Date).AddSeconds(90)
    $ready = $false
    while (-not $ready -and (Get-Date) -lt $deadline) {
        try {
            $response = Invoke-WebRequest -Uri "$baseUrl/api/loanApplications" -UseBasicParsing -TimeoutSec 5
            $ready = $response.StatusCode -eq 200
        } catch {
            Start-Sleep -Seconds 2
        }
    }
    if (-not $ready) { throw 'The app did not answer within 90 seconds. See: docker compose logs app' }

    Write-Host ''
    Write-Host "loan-portal is running at $baseUrl, using PostgreSQL." -ForegroundColor Green
    Write-Host '  Logs:            docker compose logs -f app'
    Write-Host '  Stop:            docker compose down       (keeps the database volume)'
    Write-Host '  Stop and wipe:   docker compose down -v    (deletes the database volume)'
} finally {
    Pop-Location
}
