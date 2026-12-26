param([switch]$IncludeFlows)
$ErrorActionPreference = 'Stop'
$taskRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw 'Install/start Docker Desktop before running disposable MySQL contracts. Aiven will not be used.' }
$taskDockerReady=$false
try { & docker info --format '{{.ServerVersion}}' *> $null; $taskDockerReady=($LASTEXITCODE -eq 0) } catch { $taskDockerReady=$false }
if (-not $taskDockerReady) { throw 'Docker engine is not running. Start Docker Desktop and retry. No container/database was created.' }
$taskSuffix = [Guid]::NewGuid().ToString('N').Substring(0,12)
$taskName = "trisikol-contract-$taskSuffix"
$taskDatabase = "trisikol_contract_$taskSuffix"
$taskContainerId = $null
$taskKeys = @('MYSQL_DATABASE','MYSQL_USER','MYSQL_PASSWORD','MYSQL_RANDOM_ROOT_PASSWORD','TRISIKOL_CONTRACT_URL','TRISIKOL_CONTRACT_USER','TRISIKOL_CONTRACT_PASSWORD','JAVA_HOME')
$taskBefore = @{}
foreach ($taskKey in $taskKeys) { $taskBefore[$taskKey]=[Environment]::GetEnvironmentVariable($taskKey,'Process') }
try {
    $env:MYSQL_DATABASE=$taskDatabase; $env:MYSQL_USER='trisikol_test'
    $env:MYSQL_PASSWORD=([Guid]::NewGuid().ToString('N')+[Guid]::NewGuid().ToString('N'))
    $env:MYSQL_RANDOM_ROOT_PASSWORD='yes'
    Write-Host 'Starting a disposable mysql:8.4 container bound only to 127.0.0.1. It may download the official image. No Aiven or application accounts are used.'
    $taskContainerId = (& docker run --detach --rm --name $taskName --label 'com.trisikol.contract=true' --publish '127.0.0.1::3306' --env MYSQL_DATABASE --env MYSQL_USER --env MYSQL_PASSWORD --env MYSQL_RANDOM_ROOT_PASSWORD --health-cmd 'mysqladmin ping -h127.0.0.1 --silent' --health-interval 2s --health-timeout 2s --health-retries 90 mysql:8.4 | Select-Object -Last 1)
    if ($LASTEXITCODE -ne 0 -or $taskContainerId -notmatch '^[a-f0-9]{64}$') { throw 'Disposable MySQL startup failed.' }
    # First initialization can be slow on Docker Desktop's fresh virtual disk.
    # Keep requiring actual readiness; this does not relax any application test.
    $taskDeadline=[DateTime]::UtcNow.AddSeconds(240)
    $taskProgress=[DateTime]::UtcNow.AddSeconds(15)
    do {
        $taskHealth=& docker inspect --format '{{.State.Health.Status}}' $taskName
        if ($taskHealth -eq 'healthy') { break }
        if ($taskHealth -eq 'unhealthy' -or [DateTime]::UtcNow -gt $taskDeadline) { throw "Disposable MySQL was not ready (health: $taskHealth). Credentials/log contents were not printed." }
        if ([DateTime]::UtcNow -gt $taskProgress) { Write-Host "Waiting for disposable MySQL (health: $taskHealth)..."; $taskProgress=[DateTime]::UtcNow.AddSeconds(15) }
        Start-Sleep -Seconds 2
    } while ($true)
    $taskPort=& docker port $taskName '3306/tcp'
    if ($taskPort -notmatch '^127\.0\.0\.1:([0-9]{1,5})$') { throw 'Unexpected MySQL port binding; tests refused.' }
    $env:TRISIKOL_CONTRACT_URL="jdbc:mysql://127.0.0.1:$($Matches[1])/$taskDatabase"
    $env:TRISIKOL_CONTRACT_USER='trisikol_test';$env:TRISIKOL_CONTRACT_PASSWORD=$env:MYSQL_PASSWORD
    if (-not $env:JAVA_HOME) {
        $taskCompiler=Get-Command javac -ErrorAction SilentlyContinue
        if ($taskCompiler) { $env:JAVA_HOME=Split-Path (Split-Path $taskCompiler.Source) }
        else {
            $taskCompiler=Get-ChildItem (Join-Path $env:USERPROFILE '.vscode/extensions/redhat.java-*/jre/*/bin/javac.exe') -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1
            if ($taskCompiler) { $env:JAVA_HOME=Split-Path (Split-Path $taskCompiler.FullName) }
        }
    }
    Push-Location (Join-Path $taskRoot 'trisikol-backend')
    try {
        $taskSuite='DatabaseContractTests'
        if ($IncludeFlows) { $taskSuite+=',TripIdempotencyTests,AdminAccountTests,SecurityRegressionTests,AccountSettingsTests' }
        & .\mvnw.cmd "-Dtest=$taskSuite" test
        if ($LASTEXITCODE -ne 0) { throw 'MySQL contracts/flows failed. Review the isolated test report.' }
    }
    finally { Pop-Location }
    Write-Host 'Disposable MySQL checks passed. -IncludeFlows adds real local HTTP trip/recovery/security tests with stub routing/mail. This is not an Aiven/hosted flow test.'
} finally {
    if ($taskContainerId -match '^[a-f0-9]{64}$') {
        $taskActual=& docker inspect --format '{{.Id}}' $taskName 2>$null
        if ($taskActual -eq $taskContainerId) { & docker rm --force $taskName | Out-Null; Write-Host 'Removed only this run''s disposable test container/database. Its synthetic data is not retained.' }
    }
    foreach ($taskKey in $taskBefore.Keys) { [Environment]::SetEnvironmentVariable($taskKey,$taskBefore[$taskKey],'Process') }
    $taskBefore.Clear()
}
