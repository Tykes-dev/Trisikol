$ErrorActionPreference = 'Stop'
$taskTarget = (Join-Path $PSScriptRoot 'test-preview-readiness.ps1').Replace("'", "''")
$taskCases = @(
    @{ Name='healthy-email'; Require=$true; Expected=0 },
    @{ Name='healthy-disabled'; Require=$false; Expected=0 },
    @{ Name='healthy-disabled'; Require=$true; Expected=1 },
    @{ Name='old-api'; Require=$false; Expected=1 },
    @{ Name='old-provider'; Require=$false; Expected=1 },
    @{ Name='database-down'; Require=$false; Expected=1 },
    @{ Name='missing-csrf'; Require=$false; Expected=1 },
    @{ Name='frontend-down'; Require=$false; Expected=1 }
)
foreach ($taskCase in $taskCases) {
    # Child process isolates the tested script's exit code. All HTTP is mocked.
    $taskMock = @'
$taskScenario = '__SCENARIO__'
function Invoke-WebRequest {
    param([string]$Uri, [switch]$UseBasicParsing, [int]$TimeoutSec)
    if ($Uri -like '*/health') {
        if ($taskScenario -eq 'old-api') { throw 'synthetic stale endpoint' }
        $taskBody = if ($taskScenario -eq 'database-down') { '{"status":"DOWN"}' } else { '{"status":"UP"}' }
    } elseif ($Uri -like '*/email-info') {
        if ($taskScenario -eq 'old-api') { throw 'synthetic stale endpoint' }
        $taskBody = if ($taskScenario -eq 'healthy-disabled') { '{"available":false,"registrationRequiresEmail":false}' } else { '{"available":true,"registrationRequiresEmail":true}' }
    } elseif ($Uri -like '*/csrf') {
        $taskBody = if ($taskScenario -eq 'missing-csrf') { '{"headerName":"X-CSRF-TOKEN","token":""}' } else { '{"headerName":"X-CSRF-TOKEN","token":"synthetic-only"}' }
    } else {
        if ($taskScenario -eq 'frontend-down') { throw 'synthetic frontend failure' }
        $taskBody = '<title>TrisiKol</title>'
    }
    $taskProvider = if ($taskScenario -eq 'old-provider') { 'aiven' } else { 'neon' }
    return [pscustomobject]@{ StatusCode=200; Content=$taskBody; Headers=@{'X-TrisiKol-Preview'=$taskProvider} }
}
& '__TARGET__' __REQUIRE__
'@
    $taskCode = $taskMock.Replace('__SCENARIO__', $taskCase.Name).Replace('__TARGET__', $taskTarget).Replace('__REQUIRE__', $(if ($taskCase.Require) { '-RequireEmail' } else { '' }))
    $taskEncoded = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($taskCode))
    $taskOutput = & powershell.exe -NoProfile -EncodedCommand $taskEncoded 2>&1
    if ($LASTEXITCODE -ne $taskCase.Expected) { throw "Readiness test failed: $($taskCase.Name), require-email=$($taskCase.Require). Synthetic output withheld." }
    Write-Host "PASS $($taskCase.Name), require-email=$($taskCase.Require)"
}
Write-Host '8 readiness scenarios passed. No network, cloud database or email used.'
