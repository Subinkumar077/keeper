$ErrorActionPreference = 'Stop'

$root = $PSScriptRoot
$backendPath = Join-Path $root 'backend'
$frontendPath = Join-Path $root 'frontend'

Push-Location $root
try {
    & docker compose up -d db
    if ($LASTEXITCODE -ne 0) {
        throw 'Could not start PostgreSQL. Make sure Docker Desktop is running.'
    }

    $databaseReady = $false
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        & docker compose exec -T db pg_isready -U keeper -d keeper 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) {
            $databaseReady = $true
            break
        }
        Start-Sleep -Seconds 2
    }
    if (-not $databaseReady) {
        throw 'PostgreSQL did not become ready within 60 seconds.'
    }
}
finally {
    Pop-Location
}

$frontendDependencies = Join-Path $frontendPath 'node_modules'
if (-not (Test-Path $frontendDependencies)) {
    Push-Location $frontendPath
    try {
        & npm.cmd ci
        if ($LASTEXITCODE -ne 0) {
            throw 'Could not install frontend dependencies with npm ci.'
        }
    }
    finally {
        Pop-Location
    }
}

$backendCommand = "`$env:SEED_DEMO = 'true'; & '.\mvnw.cmd' spring-boot:run"
Start-Process -FilePath 'powershell.exe' `
    -WorkingDirectory $backendPath `
    -ArgumentList @('-NoExit', '-Command', $backendCommand) | Out-Null

Start-Process -FilePath 'powershell.exe' `
    -WorkingDirectory $frontendPath `
    -ArgumentList @('-NoExit', '-Command', 'npm.cmd run dev') | Out-Null

Write-Host 'Keeper is starting in two PowerShell windows.'
Write-Host 'Frontend: http://localhost:5173'
Write-Host 'Backend health: http://localhost:8080/api/health'
