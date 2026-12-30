param([switch]$EmailDemo)
$ErrorActionPreference = 'Stop'
$previousJavaHome = $env:JAVA_HOME
$previousFixturePassword = $env:TRISIKOL_UI_FIXTURE_PASSWORD
try {
    if (-not $env:JAVA_HOME) {
        $compiler = Get-Command javac -ErrorAction SilentlyContinue
        if ($compiler) { $env:JAVA_HOME = Split-Path (Split-Path $compiler.Source) }
        else {
            $bundledCompiler = Get-ChildItem (Join-Path $env:USERPROFILE '.vscode/extensions/redhat.java-*/jre/*/bin/javac.exe') -ErrorAction SilentlyContinue |
                Sort-Object FullName -Descending | Select-Object -First 1
            if ($bundledCompiler) { $env:JAVA_HOME = Split-Path (Split-Path $bundledCompiler.FullName) }
        }
    }
    if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17 or newer.' }
    Push-Location (Join-Path $PSScriptRoot '../trisikol-backend')
    try {
        if (-not $EmailDemo -and -not (Test-Path -LiteralPath 'data/ui-tests/trisikol.mv.db')) {
            $secret = Read-Host 'Choose a local test password for all three fixture accounts (12+ characters)' -AsSecureString
            try { $env:TRISIKOL_UI_FIXTURE_PASSWORD = [Net.NetworkCredential]::new('', $secret).Password } finally { $secret.Dispose() }
            if ($env:TRISIKOL_UI_FIXTURE_PASSWORD.Length -lt 12 -or [Text.Encoding]::UTF8.GetByteCount($env:TRISIKOL_UI_FIXTURE_PASSWORD) -gt 72) {
                throw 'Choose a test password with at least 12 characters and at most 72 UTF-8 bytes.'
            }
        }
        $taskMain = if ($EmailDemo) { 'com.trisikol.ui.EmailUiTestServer' } else { 'com.trisikol.ui.UiTestServer' }
        if ($EmailDemo) { Write-Host 'Isolated fake-email preview: API 8083, in-memory H2, no real email or Aiven. Use frontend port 5181.' }
        & ./mvnw.cmd spring-boot:test-run "-Dspring-boot.run.main-class=$taskMain"
        if ($LASTEXITCODE -ne 0) { throw "UI test server exited with code $LASTEXITCODE." }
    } finally { Pop-Location }
} finally {
    $env:JAVA_HOME = $previousJavaHome
    $env:TRISIKOL_UI_FIXTURE_PASSWORD = $previousFixturePassword
}
