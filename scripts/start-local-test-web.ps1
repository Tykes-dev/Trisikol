$ErrorActionPreference = 'Stop'
$previousTarget = $env:TRISIKOL_DEV_API_TARGET
Push-Location (Join-Path $PSScriptRoot '../trisikol-web')
try {
    if (-not (Test-Path -LiteralPath 'node_modules/.bin/vite.cmd')) {
        throw 'Run npm ci inside trisikol-web before starting the local test frontend.'
    }
    $env:TRISIKOL_DEV_API_TARGET = 'http://127.0.0.1:8081'
    Write-Host 'Local test preview: http://127.0.0.1:5175/login (local test API: port 8081).'
    & npm.cmd run dev -- --mode local-test --host 127.0.0.1 --port 5175 --strictPort
    if ($LASTEXITCODE -ne 0) { throw 'The local test frontend stopped with an error.' }
} finally {
    $env:TRISIKOL_DEV_API_TARGET = $previousTarget
    Pop-Location
}
