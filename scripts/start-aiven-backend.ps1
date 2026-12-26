param(
    [switch]$BootstrapAdmin,
    [switch]$Offline,
    [switch]$EnableEmail,
    [string]$PublicBaseUrl = 'http://127.0.0.1:5176'
)
# The shared helper builds the application, prompts privately, preflights TLS,
# and retains the temporary CA truststore only while the backend is running.
$ErrorActionPreference = 'Stop'
$taskMailKeys = @('TRISIKOL_EMAIL_ENABLED', 'TRISIKOL_EMAIL_FROM', 'TRISIKOL_PUBLIC_BASE_URL', 'SMTP_HOST', 'SMTP_PORT', 'SMTP_USERNAME', 'SMTP_PASSWORD')
$taskMailBefore = @{}
$taskMailSecret = $null
$taskMailPlain = $null
try {
    foreach ($taskKey in $taskMailKeys) {
        $taskMailBefore[$taskKey] = [Environment]::GetEnvironmentVariable($taskKey, 'Process')
        [Environment]::SetEnvironmentVariable($taskKey, $null, 'Process')
    }
    $env:TRISIKOL_EMAIL_ENABLED = 'false'
    if ($EnableEmail) {
        $taskOrigin = $null
        if (-not [Uri]::TryCreate($PublicBaseUrl, [UriKind]::Absolute, [ref]$taskOrigin) -or
            $taskOrigin.UserInfo -or $taskOrigin.Query -or $taskOrigin.Fragment -or $taskOrigin.AbsolutePath -ne '/' -or
            ($taskOrigin.Scheme -ne 'https' -and -not ($taskOrigin.Scheme -eq 'http' -and $taskOrigin.Host -in @('localhost','127.0.0.1','[::1]')))) {
            throw 'PublicBaseUrl must be an HTTPS origin (HTTP is allowed only for loopback).'
        }
        Write-Host 'REAL EMAIL MODE: new passengers must verify email before booking; existing accounts keep access.'
        Write-Host 'Uses Gmail SMTP over verified STARTTLS. No sender credentials are saved or placed in Java arguments.'
        if ($taskOrigin.IsLoopback) { Write-Host 'Local preview links work only on this PC. Use the actual hosted HTTPS frontend origin before inviting remote users.' }
        $taskSender = (Read-Host 'Dedicated Gmail sender address').Trim().ToLowerInvariant()
        if ($taskSender.Length -gt 254 -or $taskSender -notmatch '^[a-z0-9._%+\-]+@gmail\.com$') { throw 'Use the dedicated Gmail address for this launcher.' }
        $taskMailSecret = Read-Host 'Gmail APP password (hidden; not your normal Gmail password)' -AsSecureString
        $taskMailPlain = ([Net.NetworkCredential]::new('', $taskMailSecret)).Password -replace '\s', ''
        if ($taskMailPlain -notmatch '^[A-Za-z0-9]{16}$') { throw 'Use the 16-character Gmail app password, not your normal account password.' }
        $env:TRISIKOL_EMAIL_ENABLED = 'true'
        $env:TRISIKOL_EMAIL_FROM = $taskSender
        $env:TRISIKOL_PUBLIC_BASE_URL = $taskOrigin.GetLeftPart([UriPartial]::Authority)
        $env:SMTP_HOST = 'smtp.gmail.com'
        $env:SMTP_PORT = '587'
        $env:SMTP_USERNAME = $taskSender
        $env:SMTP_PASSWORD = $taskMailPlain
        $taskMailPlain = $null
    }
    & (Join-Path $PSScriptRoot 'test-aiven-connection.ps1') -StartBackend -BootstrapAdmin:$BootstrapAdmin -Offline:$Offline
} finally {
    foreach ($taskKey in $taskMailBefore.Keys) { [Environment]::SetEnvironmentVariable($taskKey, $taskMailBefore[$taskKey], 'Process') }
    if ($taskMailSecret) { $taskMailSecret.Dispose() }
    $taskMailPlain = $null
    $taskMailBefore.Clear()
}
