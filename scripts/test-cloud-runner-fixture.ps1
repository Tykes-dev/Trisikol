# Tests the cloud workflow runner without touching any normal local/cloud database.
$ErrorActionPreference = 'Stop'
$taskWorkspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$taskBackend = Join-Path $taskWorkspace 'trisikol-backend'
$taskJavaHome = $env:JAVA_HOME
if (-not $taskJavaHome) {
    $taskCompiler = Get-Command javac -ErrorAction SilentlyContinue
    if ($taskCompiler) { $taskJavaHome = Split-Path (Split-Path $taskCompiler.Source) }
    else {
        $taskCompiler = Get-ChildItem (Join-Path $env:USERPROFILE '.vscode/extensions/redhat.java-*/jre/*/bin/javac.exe') -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending | Select-Object -First 1
        if ($taskCompiler) { $taskJavaHome = Split-Path (Split-Path $taskCompiler.FullName) }
    }
}
if (-not $taskJavaHome) { throw 'Set JAVA_HOME to a JDK first.' }
$taskJava = Join-Path $taskJavaHome 'bin/java.exe'
if (-not (Test-Path -LiteralPath $taskJava)) { throw 'Set JAVA_HOME to a JDK first.' }
if (Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue) { throw 'Port 8081 is occupied. No process was stopped.' }
$taskFixtureClass = Join-Path $taskBackend 'target/test-classes/com/trisikol/ui/CloudE2eFixtureServer.class'
if (-not (Test-Path -LiteralPath $taskFixtureClass)) { throw 'Run backend test compilation first.' }
$taskClasspath = (Join-Path $taskBackend 'target/test-classes') + ';' + (Join-Path $taskBackend 'target/classes') + ';' + (Get-Content (Join-Path $taskBackend 'target/account-tools.classpath') -Raw).Trim()
$taskFixtureState = @{}
$taskPreviousFixtureId = $env:TRISIKOL_E2E_FIXTURE_ID
$env:TRISIKOL_E2E_FIXTURE_ID = [Guid]::NewGuid().ToString('N')
function Start-Fixture {
    $taskLog = Join-Path $taskWorkspace ('artifacts/cloud-e2e/fixture-' + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Force -Path (Split-Path $taskLog) | Out-Null
    $taskInfo = New-Object Diagnostics.ProcessStartInfo
    $taskInfo.FileName = $taskJava
    $taskInfo.Arguments = '-cp "' + $taskClasspath + '" com.trisikol.ui.CloudE2eFixtureServer'
    $taskInfo.WorkingDirectory = $taskBackend
    $taskInfo.UseShellExecute = $false; $taskInfo.CreateNoWindow = $true
    $taskInfo.RedirectStandardInput = $true; $taskInfo.RedirectStandardOutput = $true; $taskInfo.RedirectStandardError = $true
    $taskFixtureState.Process = [Diagnostics.Process]::Start($taskInfo)
    $taskFixtureState.Output = $taskFixtureState.Process.StandardOutput.ReadToEndAsync()
    $taskFixtureState.Error = $taskFixtureState.Process.StandardError.ReadToEndAsync()
    $taskFixtureState.Log = $taskLog
    for ($taskTry=0; $taskTry -lt 60; $taskTry++) {
        if ($taskFixtureState.Process.HasExited) { throw "Fixture startup failed; inspect $taskLog.out.log" }
        try { $null = Invoke-WebRequest 'http://127.0.0.1:8081/api/auth/csrf' -UseBasicParsing -TimeoutSec 2; return } catch { Start-Sleep -Seconds 1 }
    }
    throw 'Fixture did not become ready within 60 seconds.'
}
function Stop-Fixture {
    if ($taskFixtureState.Process -and -not $taskFixtureState.Process.HasExited) {
        $taskFixtureState.Process.StandardInput.Close()
        if (-not $taskFixtureState.Process.WaitForExit(20000)) { $taskFixtureState.Process.Kill(); $taskFixtureState.Process.WaitForExit() }
        $taskFixtureState.Output.Result | Set-Content ($taskFixtureState.Log + '.out.log')
        $taskFixtureState.Error.Result | Set-Content ($taskFixtureState.Log + '.err.log')
    }
}
# Private synthetic fixture password, not a cloud credential. No interactive user input is overridden outside this script scope.
function Read-Host {
    param([string]$Prompt,[switch]$AsSecureString)
    if ($AsSecureString) { return ConvertTo-SecureString 'Isolated-e2e-only-password!' -AsPlainText -Force }
    if ($Prompt -like 'Type RUN CLOUD*') { return 'RUN FIXTURE TEST' }
    throw 'Unexpected fixture prompt.'
}
try {
    Start-Fixture
    & (Join-Path $PSScriptRoot 'test-cloud-e2e.ps1') -IsolatedFixture -ApiPort 8081 -RemotePickup -RestartFixture { Stop-Fixture; Start-Fixture }
} finally { Stop-Fixture; $env:TRISIKOL_E2E_FIXTURE_ID = $taskPreviousFixtureId }
