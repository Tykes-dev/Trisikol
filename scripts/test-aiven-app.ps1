param(
    [switch]$AfterRestart,
    [ValidatePattern('^[A-Za-z0-9_-]{1,32}$')][string]$CheckName = 'passenger',
    # 8081 is reserved for isolated fixture-server verification, not cloud evidence.
    [ValidateSet(8081, 8082)][int]$ApiPort = 8082
)
$ErrorActionPreference = 'Stop'
$taskRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$taskArtifactFolder = Join-Path $taskRoot 'artifacts/aiven-setup'
$taskMarkerPath = Join-Path $taskArtifactFolder "$CheckName-$ApiPort.json"
$taskApiUrl = "http://127.0.0.1:$ApiPort/api"
$taskSession = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$taskPassword = $null
$taskPlainPassword = $null

function Invoke-TaskApi {
    param([string]$Method, [string]$Path, $Body, [switch]$Csrf,
        [string]$ContentType = 'application/json', [int]$ExpectedStatus = 200)
    $taskHeaders = @{}
    if ($Csrf) {
        $taskToken = Invoke-TaskApi -Method GET -Path '/auth/csrf'
        $taskHeaders[$taskToken.headerName] = $taskToken.token
    }
    $taskRequest = @{
        Uri = "$taskApiUrl$Path"; Method = $Method; WebSession = $taskSession
        Headers = $taskHeaders; UseBasicParsing = $true; TimeoutSec = 20; ErrorAction = 'Stop'
    }
    if ($null -ne $Body) { $taskRequest.Body = $Body; $taskRequest.ContentType = $ContentType }
    try { $taskResponse = Invoke-WebRequest @taskRequest }
    catch {
        $taskStatus = 0
        if ($_.Exception.Response) { $taskStatus = [int]$_.Exception.Response.StatusCode }
        if ($taskStatus -eq $ExpectedStatus) { return }
        throw "API check failed: $Method $Path returned HTTP $taskStatus (expected $ExpectedStatus). Check the local backend terminal; no response body or password was printed."
    }
    if ([int]$taskResponse.StatusCode -ne $ExpectedStatus) { throw "Unexpected response status from $Method $Path." }
    if ($taskResponse.Content) { return ($taskResponse.Content | ConvertFrom-Json) }
}

try {
    if ($AfterRestart) {
        if (-not (Test-Path -LiteralPath $taskMarkerPath)) { throw 'Run the initial check before the restart check, using the same CheckName and ApiPort.' }
        $taskMarker = Get-Content -LiteralPath $taskMarkerPath -Raw | ConvertFrom-Json
        Write-Host "Verifying saved synthetic passenger $($taskMarker.mobile) after restart."
    } else {
        if (Test-Path -LiteralPath $taskMarkerPath) { throw 'A check marker already exists. Use -AfterRestart to verify it, or choose a different -CheckName for a new synthetic account.' }
        $taskMarker = [pscustomobject]@{
            mobile = ('09' + (Get-Random -Minimum 100000000 -Maximum 1000000000))
            name = ('Persistence check ' + [Guid]::NewGuid().ToString('N').Substring(0, 12))
            id = $null
        }
        Write-Host 'This check WILL create one synthetic passenger and save its profile name. No trips or route calls are made.'
    }
    if ($ApiPort -eq 8081) { Write-Host 'ISOLATED FIXTURE MODE: these results are not Aiven/MySQL verification.' }
    $taskPassword = Read-Host 'Synthetic passenger APP password (12+ characters; remember it for the restart check)' -AsSecureString
    $taskPlainPassword = ([Net.NetworkCredential]::new('', $taskPassword)).Password
    if ($taskPlainPassword.Length -lt 12 -or [Text.Encoding]::UTF8.GetByteCount($taskPlainPassword) -gt 72) {
        throw 'Use an app password with 12+ characters and at most 72 UTF-8 bytes.'
    }
    Invoke-TaskApi -Method GET -Path '/auth/me' -ExpectedStatus 401
    if (-not $AfterRestart) {
        $taskRegistration = @{ name = 'Synthetic passenger'; mobile = $taskMarker.mobile; password = $taskPlainPassword } | ConvertTo-Json -Compress
        Invoke-TaskApi -Method POST -Path '/auth/register' -Body $taskRegistration -ExpectedStatus 403
        $taskCreated = Invoke-TaskApi -Method POST -Path '/auth/register' -Body $taskRegistration -Csrf -ExpectedStatus 201
        if ($taskCreated.role -ne 'PASSENGER') { throw 'Public registration did not return a passenger account.' }
        $taskMarker.id = $taskCreated.id
        # Save recovery metadata immediately after account creation, but NEVER its password/cookies.
        New-Item -ItemType Directory -Force -Path $taskArtifactFolder | Out-Null
        $taskMarker | ConvertTo-Json | Set-Content -LiteralPath $taskMarkerPath -Encoding UTF8
        $taskRegistration = $null
        Write-Host 'Passenger registration and missing-CSRF rejection: PASS'
    }
    $taskLogin = @{ mobile = $taskMarker.mobile; password = $taskPlainPassword }
    Invoke-TaskApi -Method POST -Path '/auth/login' -Body $taskLogin -ContentType 'application/x-www-form-urlencoded' -Csrf -ExpectedStatus 204
    $taskLogin = $null
    if (-not $AfterRestart) {
        $taskProfileBody = @{ name = $taskMarker.name } | ConvertTo-Json -Compress
        $null = Invoke-TaskApi -Method PUT -Path '/auth/profile' -Body $taskProfileBody -Csrf
    }
    $taskMe = Invoke-TaskApi -Method GET -Path '/auth/me'
    if ($taskMe.role -ne 'PASSENGER' -or $taskMe.mobile -ne $taskMarker.mobile -or
        $taskMe.name -ne $taskMarker.name -or [string]$taskMe.id -ne [string]$taskMarker.id) {
        throw 'Saved passenger identity/profile does not match the check marker.'
    }
    $null = Invoke-TaskApi -Method GET -Path '/passenger/profile'
    Invoke-TaskApi -Method GET -Path '/admin/profile' -ExpectedStatus 403
    Invoke-TaskApi -Method GET -Path '/driver/profile' -ExpectedStatus 403
    $taskFare = Invoke-TaskApi -Method GET -Path '/fares/current'
    if (-not $taskFare.policyId) { throw 'The seeded fare policy is missing.' }
    Invoke-TaskApi -Method POST -Path '/auth/logout' -Csrf -ExpectedStatus 204
    Invoke-TaskApi -Method GET -Path '/auth/me' -ExpectedStatus 401
    Write-Host 'Login, saved profile, fare-policy read, role boundaries and logout: PASS'
    if ($AfterRestart) { Write-Host 'Saved passenger identity/profile verification: PASS (valid restart evidence only if you actually restarted the backend).' }
    else { Write-Host 'Now stop/restart the Aiven backend, then rerun this script with -AfterRestart and the SAME passenger app password.' }
    Write-Host "Synthetic mobile: $($taskMarker.mobile). Private check marker: $taskMarkerPath"
    Write-Host 'No passwords, session cookies or CSRF tokens were saved. The synthetic account remains in the selected database.'
} finally {
    $taskPlainPassword = $null
    $taskRegistration = $null
    $taskLogin = $null
    $taskSession = $null
    if ($taskPassword) { $taskPassword.Dispose() }
}
