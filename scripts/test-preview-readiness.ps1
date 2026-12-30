param([switch]$RequireEmail)
$ErrorActionPreference = 'Stop'

# Read-only localhost probes: no login, account/trip changes or email requests.
function Read-PreviewJson([string]$Url) {
    try {
        $taskResponse = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 5
        if ($taskResponse.StatusCode -ne 200) { return $null }
        if ($Url.EndsWith('/health') -and $taskResponse.Headers['X-TrisiKol-Preview'] -ne 'neon') { return $null }
        return ($taskResponse.Content | ConvertFrom-Json)
    } catch { return $null }
}
function Test-PreviewHtml([string]$Url) {
    try {
        $taskResponse = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 5
        return $taskResponse.StatusCode -eq 200 -and $taskResponse.Content -match '<title>TrisiKol</title>'
    } catch { return $false }
}

$taskDirect = Read-PreviewJson 'http://127.0.0.1:8082/api/health'
$taskProxy = Read-PreviewJson 'http://127.0.0.1:5176/api/health'
$taskCsrf = Read-PreviewJson 'http://127.0.0.1:5176/api/auth/csrf'
$taskEmail = Read-PreviewJson 'http://127.0.0.1:5176/api/auth/email-info'
$taskPages = $true
foreach ($taskPage in @('login','passenger','driver','admin','account-email')) {
    if (-not (Test-PreviewHtml "http://127.0.0.1:5176/$taskPage")) { $taskPages = $false }
}
$taskCurrent = $null -ne $taskEmail -and $null -ne $taskEmail.available -and $null -ne $taskEmail.registrationRequiresEmail
$taskReady = $taskDirect.status -eq 'UP' -and $taskProxy.status -eq 'UP' -and $taskCsrf.headerName -eq 'X-CSRF-TOKEN' -and
    -not [string]::IsNullOrWhiteSpace($taskCsrf.token) -and $taskPages -and $taskCurrent
$taskEmailConfigured = $taskCurrent -and $taskEmail.available -eq $true -and $taskEmail.registrationRequiresEmail -eq $true
[pscustomobject]@{
    ReadyForManualRoleTest = [bool]$taskReady
    DatabaseHealth = ($taskDirect.status -eq 'UP')
    FrontendApiProxy = ($taskProxy.status -eq 'UP')
    RolePagesLoad = [bool]$taskPages
    CurrentEmailEndpoints = [bool]$taskCurrent
    EmailConfigured = [bool]$taskEmailConfigured
    BrowserUrl = 'http://127.0.0.1:5176/login'
}
Write-Host 'Readiness is not a passed role-flow test, account check or proof of email delivery. No records or emails were created.'
if (-not $taskReady) {
    Write-Host 'Stop the old TrisiKol backend with Ctrl+C, then run .\Start-TrisiKol.cmd and enter your Neon credentials privately.'
    Write-Host 'Check the Neon connection settings and recheck after startup.'
    exit 1
}
if ($RequireEmail -and -not $taskEmailConfigured) {
    Write-Host 'Basic role testing is available, but email tests need a restart with -EnableEmail. Mailbox delivery must then be checked manually.'
    exit 1
}
if (-not $taskEmailConfigured) { Write-Host 'Email is disabled/unavailable; skip verification/recovery tests until configured.' }
exit 0
