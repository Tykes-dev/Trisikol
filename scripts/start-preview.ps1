param(
    [switch]$CheckOnly,
    [switch]$NoBrowser,
    [switch]$EnableEmail,
    [switch]$BootstrapAdmin,
    [string]$PublicBaseUrl = 'http://127.0.0.1:5176'
)
$ErrorActionPreference = 'Stop'
$taskRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$taskApiUrl = 'http://127.0.0.1:8082/api/auth/csrf'
$taskWebUrl = 'http://127.0.0.1:5176/login'
$taskBrowserJob = $null
$taskOwnedWeb = $null

function Test-PreviewPort([int]$Port) {
    $taskClient = New-Object Net.Sockets.TcpClient
    try {
        $taskConnect = $taskClient.BeginConnect('127.0.0.1', $Port, $null, $null)
        if (-not $taskConnect.AsyncWaitHandle.WaitOne(500)) { return $false }
        $taskClient.EndConnect($taskConnect)
        return $true
    } catch { return $false }
    finally { $taskClient.Dispose() }
}
function Test-PreviewApi([string]$Url) {
    try {
        $taskResponse = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 3
        $taskToken = $taskResponse.Content | ConvertFrom-Json
        if ($taskResponse.StatusCode -ne 200 -or $taskToken.headerName -ne 'X-CSRF-TOKEN' -or [string]::IsNullOrWhiteSpace($taskToken.token)) { return $false }
        $taskHealthResponse = Invoke-WebRequest -Uri ($Url -replace '/auth/csrf$', '/health') -UseBasicParsing -TimeoutSec 3
        if ($taskHealthResponse.Headers['X-TrisiKol-Preview'] -ne 'neon') { return $false }
        $taskHealth = $taskHealthResponse.Content | ConvertFrom-Json
        $taskEmail = (Invoke-WebRequest -Uri ($Url -replace '/csrf$', '/email-info') -UseBasicParsing -TimeoutSec 3).Content | ConvertFrom-Json
        return $taskHealth.status -eq 'UP' -and $null -ne $taskEmail.available -and $null -ne $taskEmail.registrationRequiresEmail
    } catch { return $false }
}
function Test-PreviewWeb {
    try {
        $taskResponse = Invoke-WebRequest -Uri $taskWebUrl -UseBasicParsing -TimeoutSec 3
        return $taskResponse.StatusCode -eq 200 -and $taskResponse.Content -match '<title>TrisiKol</title>' -and (Test-PreviewApi 'http://127.0.0.1:5176/api/auth/csrf')
    } catch { return $false }
}
function Start-PreviewBrowserWatcher {
    Start-Job -ScriptBlock {
        # The backend builds/prompts in the main window. Do not assume it is ready
        # after a fixed delay or expose a browser error while waiting for input.
        while ($true) {
            try {
                $api = Invoke-WebRequest 'http://127.0.0.1:8082/api/auth/csrf' -UseBasicParsing -TimeoutSec 3
                $page = Invoke-WebRequest 'http://127.0.0.1:5176/login' -UseBasicParsing -TimeoutSec 3
                $proxy = Invoke-WebRequest 'http://127.0.0.1:5176/api/auth/csrf' -UseBasicParsing -TimeoutSec 3
                $healthResponse = Invoke-WebRequest 'http://127.0.0.1:5176/api/health' -UseBasicParsing -TimeoutSec 3
                $health = $healthResponse.Content | ConvertFrom-Json
                $email = (Invoke-WebRequest 'http://127.0.0.1:5176/api/auth/email-info' -UseBasicParsing -TimeoutSec 3).Content | ConvertFrom-Json
                $token = $proxy.Content | ConvertFrom-Json
                if ($api.StatusCode -eq 200 -and $page.StatusCode -eq 200 -and $page.Content -match '<title>TrisiKol</title>' -and $token.headerName -eq 'X-CSRF-TOKEN' -and $token.token -and $health.status -eq 'UP' -and $healthResponse.Headers['X-TrisiKol-Preview'] -eq 'neon' -and $null -ne $email.available) {
                    Start-Process 'http://127.0.0.1:5176/login'
                    return
                }
            } catch { }
            Start-Sleep -Seconds 1
        }
    }
}
function Stop-OwnedPreviewWeb($Process) {
    if (-not $Process -or $Process.HasExited) { return }
    $taskCurrent = Get-Process -Id $Process.Id -ErrorAction SilentlyContinue
    # Validate process identity before stopping only the frontend tree we started.
    if ($taskCurrent -and $taskCurrent.StartTime.ToUniversalTime().Ticks -eq $Process.StartTime.ToUniversalTime().Ticks) {
        & "$env:SystemRoot\System32\taskkill.exe" /PID $Process.Id /T /F | Out-Null
    }
}

try {
    Write-Host 'TrisiKol - local browser preview using Neon PostgreSQL'
    Write-Host 'This preview runs locally. The launcher uses the private Neon environment file when available.'
    $taskApiReady = Test-PreviewApi $taskApiUrl
    $taskWebReady = Test-PreviewWeb
    if ($CheckOnly) {
        [pscustomobject]@{ BackendReady=$taskApiReady; FrontendReady=$taskWebReady; BrowserUrl=$taskWebUrl }
        return
    }
    if ($BootstrapAdmin -and $taskApiReady) { throw 'Stop the current backend before first-admin setup.' }
    if ($EnableEmail -and $taskApiReady) {
        try { $taskEmailInfo = Invoke-RestMethod 'http://127.0.0.1:8082/api/auth/email-info' -TimeoutSec 3 }
        catch { throw 'Cannot confirm email configuration on the running backend. Stop its terminal with Ctrl+C and rerun this launcher with -EnableEmail. No process was stopped.' }
        if (-not $taskEmailInfo.available) { throw 'The running backend has email disabled or unavailable. Stop its terminal with Ctrl+C, then rerun with -EnableEmail. No process was stopped.' }
        Write-Host 'Reusing email-enabled backend. This configuration check does not prove mailbox delivery.'
    }
    Write-Host 'Combined startup: frontend + backend. No separate startup file is needed.'
    Write-Host "Application address: $taskWebUrl"
    Write-Host 'The browser opens only after the frontend and its backend connection are ready.'
    if (-not (Get-Command npm.cmd -ErrorAction SilentlyContinue)) { throw 'Node.js/npm is required. Install Node.js before starting the preview.' }
    if (-not (Test-Path -LiteralPath (Join-Path $taskRoot 'trisikol-web/node_modules') -PathType Container)) { throw 'Frontend dependencies are missing. Run npm ci inside trisikol-web first.' }
    if (-not $taskApiReady) {
        if (Test-PreviewPort 8082) { throw 'Port 8082 is occupied by an older/unhealthy API or another service. Stop the OLD backend terminal with Ctrl+C, then rerun this launcher to rebuild the latest code. No process was stopped.' }
        # An existing frontend can be reused while its API is offline, but do not
        # hijack an unrelated listener or terminate any existing service.
        $taskWebListening = Test-PreviewPort 5176
        if ($taskWebListening) {
            try { $taskHtml = Invoke-WebRequest $taskWebUrl -UseBasicParsing -TimeoutSec 3 }
            catch { throw 'Port 5176 is occupied and its frontend is not responding. No process was stopped.' }
            if ($taskHtml.StatusCode -ne 200 -or $taskHtml.Content -notmatch '<title>TrisiKol</title>') { throw 'Port 5176 is not the TrisiKol frontend. No process was stopped.' }
        } else {
            Write-Host 'Starting the frontend in the background before starting the backend...'
            $taskLogDirectory = Join-Path $taskRoot 'artifacts/preview'
            New-Item -ItemType Directory -Force -Path $taskLogDirectory | Out-Null
            $taskLogStem = Join-Path $taskLogDirectory ([Guid]::NewGuid().ToString('N'))
            $taskWebScript = Join-Path $PSScriptRoot 'start-aiven-web.ps1'
            $taskOwnedWeb = Start-Process -FilePath 'powershell.exe' -WorkingDirectory $taskRoot -WindowStyle Hidden -PassThru -RedirectStandardOutput "$taskLogStem.out.log" -RedirectStandardError "$taskLogStem.err.log" -ArgumentList @('-NoProfile','-ExecutionPolicy','Bypass','-File',('"' + $taskWebScript + '"'))
            # Start Vite before requesting credentials, so dependency/port failures
            # cannot masquerade as an endless database-password wait.
            $taskWebDeadline = [DateTime]::UtcNow.AddSeconds(45)
            do {
                if ($taskOwnedWeb.HasExited) { throw "Frontend exited. Check $taskLogStem.err.log" }
                try { $taskHtml = Invoke-WebRequest $taskWebUrl -UseBasicParsing -TimeoutSec 2 } catch { $taskHtml = $null }
                if ($taskHtml -and $taskHtml.StatusCode -eq 200 -and $taskHtml.Content -match '<title>TrisiKol</title>') { break }
                if ([DateTime]::UtcNow -gt $taskWebDeadline) { throw "Frontend startup timed out. Check $taskLogStem.err.log" }
                Start-Sleep -Seconds 1
            } while ($true)
            Write-Host "Frontend ready. Diagnostic logs: $taskLogDirectory"
        }
        if (-not $NoBrowser) { $taskBrowserJob = Start-PreviewBrowserWatcher }
        Write-Host 'Starting backend IN THIS WINDOW. Build output and the password prompt will appear below.'
        Write-Host 'If Neon credentials are not linked locally, enter the direct settings at the prompts.'
        Write-Host 'Flyway applies any pending PostgreSQL migrations during startup.'
        Write-Host 'The browser opens after both services are ready. Keep this window open; Ctrl+C stops this run.'
        & (Join-Path $PSScriptRoot 'start-neon-backend.ps1') -EnableEmail:$EnableEmail -BootstrapAdmin:$BootstrapAdmin -PublicBaseUrl $PublicBaseUrl
        return
    } else { Write-Host 'Using the already-running TrisiKol API on port 8082.' }
    # An existing frontend may have been unhealthy only because its API was stopped.
    $taskWebReady = Test-PreviewWeb
    if ($taskWebReady) {
        Write-Host "Using the already-running preview: $taskWebUrl"
        if (-not $NoBrowser) { Start-Process $taskWebUrl }
        return
    }
    if (Test-PreviewPort 5176) { throw 'Port 5176 is occupied but the TrisiKol preview/API proxy is not ready. Check the existing frontend terminal; no process was stopped.' }
    if (-not $NoBrowser) {
        # A short-lived hidden readiness watcher opens the default browser only after
        # the HTML and API proxy work. It receives no credentials or device location.
        $taskBrowserJob = Start-PreviewBrowserWatcher
    }
    Write-Host "Starting frontend. Your default browser will open at $taskWebUrl (unless -NoBrowser is selected)."
    Write-Host 'Keep this window open. Ctrl+C stops this frontend; use Ctrl+C in the backend window to stop that separately.'
    & (Join-Path $PSScriptRoot 'start-aiven-web.ps1')
} catch {
    Write-Host ('Preview startup stopped: ' + $_.Exception.Message) -ForegroundColor Red
    exit 1
} finally {
    if ($taskBrowserJob) {
        if ($taskBrowserJob.State -eq 'Running') { Stop-Job $taskBrowserJob }
        Receive-Job $taskBrowserJob -ErrorAction SilentlyContinue
        Remove-Job $taskBrowserJob -Force
    }
    Stop-OwnedPreviewWeb $taskOwnedWeb
}
