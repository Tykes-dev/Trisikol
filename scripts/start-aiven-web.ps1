$ErrorActionPreference = 'Stop'
$taskPreviousTarget = $env:TRISIKOL_DEV_API_TARGET
try {
    $env:TRISIKOL_DEV_API_TARGET = 'http://127.0.0.1:8082'
    Push-Location (Join-Path $PSScriptRoot '../trisikol-web')
    try {
        if (-not (Test-Path node_modules)) { throw 'Install frontend dependencies with npm ci in trisikol-web first.' }
        Write-Host 'Cloud-database preview: http://127.0.0.1:5176/login (API: port 8082). Use a private browser window.'
        & npm.cmd run dev -- --host 127.0.0.1 --port 5176 --strictPort
        if ($LASTEXITCODE -ne 0) { throw 'Cloud-database frontend exited with an error. Check whether port 5176 is already in use.' }
    } finally { Pop-Location }
} finally { $env:TRISIKOL_DEV_API_TARGET = $taskPreviousTarget }
