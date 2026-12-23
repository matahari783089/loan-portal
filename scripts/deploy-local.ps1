<#
.SYNOPSIS
    Builds loan-portal and runs it with PostgreSQL and Keycloak on the local Docker engine (Rancher Desktop), using
    compose.yaml.

.DESCRIPTION
    1. Checks that Docker is running.
    2. Builds the jar with the Maven wrapper (with tests, unless -SkipTests).
    3. Removes any loan-portal container that compose didn't create (named volumes are kept).
    4. Builds the image and starts PostgreSQL, Keycloak and the app with docker compose, waiting for PostgreSQL and
       Keycloak to be healthy, and removes containers of services no longer in compose.yaml.
    5. Smoke test: waits until the app answers on the public repayment estimate, checks that the app's log shows a
       PostgreSQL connection, not in-memory H2, that Keycloak's loan-portal realm names the issuer the app expects,
       and that every RSA signing key in the realm is at least loanportal.security.min-key-length bits. Every other
       endpoint needs a token (LP-4); see the README for signing in.

    POSTGRES_PASSWORD and the Keycloak names must be set in the environment or in the git-ignored .env file (see
    .env.example).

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

    # Every loan-portal container comes from compose.yaml. One started another way (e.g. `docker run`) can hold a port
    # and be mistaken for the compose database (INC-15), so remove it. Named volumes are kept.
    Write-Host '==> Removing loan-portal containers that compose did not create' -ForegroundColor Cyan
    # Two lists rather than one --format with the label: Windows PowerShell 5.1 drops the quotes inside
    # {{.Label "..."}} when it passes the argument to docker.
    $named = @(docker ps --all --filter 'name=loan-portal' --format '{{.Names}}')
    if ($LASTEXITCODE -ne 0) { throw 'Could not list containers.' }
    $fromCompose = @(docker ps --all --filter 'label=com.docker.compose.project=loan-portal' --format '{{.Names}}')
    if ($LASTEXITCODE -ne 0) { throw 'Could not list containers.' }
    foreach ($name in $named) {
        if ($name -like 'loan-portal*' -and $fromCompose -notcontains $name) {
            Write-Host "    Removing $name"
            docker rm --force $name | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "Could not remove container $name." }
        }
    }

    # compose recreates containers whose image or settings changed; --remove-orphans also removes containers of
    # services no longer in compose.yaml, so no old container outlives a deployment.
    Write-Host '==> Building the image and starting PostgreSQL, Keycloak and the app' -ForegroundColor Cyan
    docker compose up --detach --build --wait --remove-orphans
    if ($LASTEXITCODE -ne 0) { throw 'docker compose up failed. See: docker compose logs' }

    $appPort = if ($env:APP_PORT) { $env:APP_PORT } else { '8080' }
    $baseUrl = "http://localhost:$appPort"
    Write-Host "==> Waiting for the app at $baseUrl" -ForegroundColor Cyan
    # The repayment estimate is the one endpoint without a token (LP-4); the database is checked from the log below.
    $deadline = (Get-Date).AddSeconds(90)
    $ready = $false
    while (-not $ready -and (Get-Date) -lt $deadline) {
        try {
            $estimate = "$baseUrl/api/repaymentEstimates?amount=25000&annualRate=6.5&termMonths=48"
            $response = Invoke-WebRequest -Uri $estimate -UseBasicParsing -TimeoutSec 5
            $ready = $response.StatusCode -eq 200
        } catch {
            Start-Sleep -Seconds 2
        }
    }
    if (-not $ready) { throw 'The app did not answer within 90 seconds. See: docker compose logs app' }

    # A 200 alone doesn't prove PostgreSQL: an image without the postgres profile's settings falls back to in-memory
    # H2 and answers too (INC-16). Hibernate logs the JDBC URL it connected to at startup.
    Write-Host '==> Checking the app uses PostgreSQL' -ForegroundColor Cyan
    $appLog = docker compose logs app 2>&1 | Out-String
    if ($appLog -notmatch 'jdbc:postgresql') {
        $other = [regex]::Match($appLog, 'jdbc:[a-z0-9]+').Value
        if (-not $other) { $other = 'no JDBC URL found' }
        throw "The app is not using PostgreSQL ($other). See: docker compose logs app"
    }

    # The app accepts only tokens whose issuer is this address (loanportal.security.issuer, LP-4 D-2).
    Write-Host '==> Checking Keycloak''s loan-portal realm' -ForegroundColor Cyan
    $issuer = 'http://localhost:8180/realms/loan-portal'
    $discovery = Invoke-RestMethod -Uri "$issuer/.well-known/openid-configuration" -TimeoutSec 10
    if ($discovery.issuer -ne $issuer) {
        throw "Keycloak's realm names the issuer '$($discovery.issuer)', not '$issuer'. See: docker compose logs keycloak"
    }

    # Every RSA signing key must be at least loanportal.security.min-key-length bits (LP-4 AC-13, D-10, TC-13.2), the
    # one setting for the minimum, read from application.properties.
    $setting = Select-String -Path 'src\main\resources\application.properties' `
        -Pattern '^loanportal\.security\.min-key-length=(\d+)\s*$'
    if (-not $setting) { throw 'loanportal.security.min-key-length is not set in application.properties.' }
    $minBits = [int]$setting.Matches[0].Groups[1].Value
    $keySet = Invoke-RestMethod -Uri "$issuer/protocol/openid-connect/certs" -TimeoutSec 10
    $signingKeys = @($keySet.keys | Where-Object { $_.kty -eq 'RSA' -and $_.use -eq 'sig' })
    if ($signingKeys.Count -eq 0) { throw "Keycloak's realm has no RSA signing key. See: docker compose logs keycloak" }
    foreach ($key in $signingKeys) {
        # The modulus n is base64url without padding. Its size in bits counts from the highest set bit, after any
        # leading zero bytes (RFC 7518, 6.3.1.1), not whole bytes.
        $n = $key.n.Replace('-', '+').Replace('_', '/')
        switch ($n.Length % 4) { 2 { $n += '==' } 3 { $n += '=' } }
        $bytes = [Convert]::FromBase64String($n)
        $first = 0
        while ($first -lt $bytes.Length -and $bytes[$first] -eq 0) { $first++ }
        $bits = 0
        if ($first -lt $bytes.Length) {
            $top = [int]$bytes[$first]
            $topBits = 0
            while ($top -gt 0) { $topBits++; $top = $top -shr 1 }
            $bits = ($bytes.Length - $first - 1) * 8 + $topBits
        }
        if ($bits -lt $minBits) {
            throw "Signing key $($key.kid) is $bits bits, below loanportal.security.min-key-length ($minBits). Add a larger key in Keycloak at a higher priority, then disable this one."
        }
        Write-Host "    Signing key $($key.kid): $bits bits (minimum $minBits)"
    }

    Write-Host ''
    Write-Host "loan-portal is running at $baseUrl, using PostgreSQL, with Keycloak at $issuer." -ForegroundColor Green
    Write-Host '  Sign in:         see the README (Postman, or a client credentials token for the reader)'
    Write-Host '  Logs:            docker compose logs -f app'
    Write-Host '  Stop:            docker compose down       (keeps the database volume)'
    Write-Host '  Stop and wipe:   docker compose down -v    (deletes the database volume)'
} finally {
    Pop-Location
}
