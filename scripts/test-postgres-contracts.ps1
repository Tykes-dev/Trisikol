$ErrorActionPreference = 'Stop'
$suffix = [Guid]::NewGuid().ToString('N').Substring(0,12)
$database = "trisikol_contract_$suffix"
$name = "trisikol-postgres-$suffix"
$owner = $null
$previous = @{}
foreach ($key in @('POSTGRES_DB','POSTGRES_USER','POSTGRES_PASSWORD','TRISIKOL_CONTRACT_URL','TRISIKOL_CONTRACT_USER','TRISIKOL_CONTRACT_PASSWORD')) {
    $previous[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
}
try {
    $env:POSTGRES_DB = $database
    $env:POSTGRES_USER = 'trisikol_test'
    $env:POSTGRES_PASSWORD = [Guid]::NewGuid().ToString('N')
    $owner = docker run --detach --rm --name $name --publish '127.0.0.1::5432' --env POSTGRES_DB --env POSTGRES_USER --env POSTGRES_PASSWORD postgres:17
    if ($LASTEXITCODE -ne 0 -or $owner -notmatch '^[a-f0-9]{64}$') { throw 'Disposable PostgreSQL startup failed.' }
    $deadline = [DateTime]::UtcNow.AddMinutes(3)
    do {
        docker exec $owner pg_isready -h 127.0.0.1 -U trisikol_test -d $database | Out-Null
        if ($LASTEXITCODE -eq 0) { break }
        if ([DateTime]::UtcNow -ge $deadline) { throw 'Disposable PostgreSQL did not become ready.' }
        Start-Sleep -Seconds 2
    } while ($true)
    $binding = docker port $owner '5432/tcp'
    if ($LASTEXITCODE -ne 0 -or $binding -notmatch '^127\.0\.0\.1:([0-9]{1,5})$') { throw 'Unexpected PostgreSQL port binding.' }
    $env:TRISIKOL_CONTRACT_URL = "jdbc:postgresql://127.0.0.1:$($Matches[1])/$database"
    $env:TRISIKOL_CONTRACT_USER = 'trisikol_test'
    $env:TRISIKOL_CONTRACT_PASSWORD = $env:POSTGRES_PASSWORD
    Push-Location (Join-Path $PSScriptRoot '../trisikol-backend')
    try {
        & .\mvnw.cmd '-Dtest=DatabaseContractTests,TripIdempotencyTests,AdminAccountTests,AccountSettingsTests,SecurityRegressionTests' test
        if ($LASTEXITCODE -ne 0) { throw 'Disposable PostgreSQL tests failed.' }
    } finally { Pop-Location }
} finally {
    foreach ($key in $previous.Keys) { [Environment]::SetEnvironmentVariable($key, $previous[$key], 'Process') }
    if ($owner -match '^[a-f0-9]{64}$') { docker rm --force --volumes $owner | Out-Null }
}
