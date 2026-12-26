$ErrorActionPreference = 'Stop'
$taskRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$taskInput = Join-Path $taskRoot 'artifacts/security-maven-dependencies.txt'
if (-not (Test-Path -LiteralPath $taskInput)) { throw 'Generate artifacts/security-maven-dependencies.txt using Maven dependency:list first.' }
$taskPackages = @()
foreach ($taskLine in Get-Content -LiteralPath $taskInput) {
    if ($taskLine -match '^\s+(?<group>[^:\s]+):(?<artifact>[^:\s]+):(?<type>[^:\s]+):(?:(?<classifier>[^:\s]+):)?(?<version>[^:\s]+):(?<scope>compile|runtime)\b') {
        $taskPackages += [pscustomobject]@{ Name=($Matches.group+':'+$Matches.artifact); Version=$Matches.version }
    } elseif ($taskLine -match '^\s+[^:\s]+:[^:\s]+:[^:\s]+:') { throw 'Unrecognized dependency coordinate; scan is incomplete.' }
}
if ($taskPackages.Count -eq 0 -or $taskPackages.Count -gt 1000) { throw 'Expected 1-1000 resolved runtime packages.' }
Write-Host "Querying OSV for $($taskPackages.Count) public Maven package names/versions only. No source code, account data or credentials are sent."
$taskQueries = @($taskPackages | ForEach-Object { @{ package=@{ ecosystem='Maven'; name=$_.Name }; version=$_.Version } })
$taskResponse = Invoke-RestMethod -Method Post -Uri 'https://api.osv.dev/v1/querybatch' -ContentType 'application/json' -Body (@{ queries=$taskQueries } | ConvertTo-Json -Depth 8) -TimeoutSec 60
if (@($taskResponse.results).Count -ne $taskPackages.Count) { throw 'Incomplete OSV response; no clean result can be claimed.' }
$taskReport = @()
for ($taskIndex=0; $taskIndex -lt $taskPackages.Count; $taskIndex++) {
    $taskResult = $taskResponse.results[$taskIndex]
    if ($taskResult.next_page_token) { throw 'OSV response is paginated; scan is incomplete. Use the official OSV scanner for full results.' }
    $taskReport += [pscustomobject]@{ Name=$taskPackages[$taskIndex].Name; Version=$taskPackages[$taskIndex].Version; Vulnerabilities=@($taskResult.vulns | ForEach-Object { $_.id } | Where-Object { -not [string]::IsNullOrWhiteSpace($_) }) }
}
$taskOutput = Join-Path $taskRoot 'artifacts/security-backend-osv.json'
$taskReport | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $taskOutput -Encoding UTF8
$taskAffected = @($taskReport | Where-Object { $_.Vulnerabilities.Count -gt 0 })
$taskAffected | Format-Table Name,Version,@{Name='Advisory IDs';Expression={$_.Vulnerabilities -join ', '}} -Wrap
Write-Host "OSV package/version matches: $($taskAffected.Count) affected out of $($taskPackages.Count). This does not establish reachability, exploitability or complete CVE coverage."
Write-Host "Local report: $taskOutput"
if ($taskAffected.Count -gt 0) { exit 1 }
