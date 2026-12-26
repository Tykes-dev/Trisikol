param(
    [switch]$CheckSetup,
    [switch]$SelfTest,
    [switch]$Offline,
    [switch]$StartBackend,
    [switch]$BootstrapAdmin,
    [ValidateSet('list-admins', 'reset-admin', 'setup-test-users', 'reset-test-passwords', 'delete-unused-passenger')][string]$OwnerAction,
    [string]$Mobile
)
$ErrorActionPreference = 'Stop'
$taskRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$taskJavaHomeBefore = $env:JAVA_HOME
$taskPassword = $null
$taskAdminPassword = $null
$taskOwnerPassword = $null
$taskOwnerConfirmation = $null
$taskSavedEnvironment = @{}
try {
    if ($StartBackend -and ($CheckSetup -or $SelfTest)) { throw 'Use -StartBackend separately from setup/self-test modes.' }
    if ($OwnerAction -and ($StartBackend -or $BootstrapAdmin -or $CheckSetup -or $SelfTest)) { throw 'Run owner maintenance separately from startup and local checks.' }
    if ($BootstrapAdmin -and -not $StartBackend) { throw '-BootstrapAdmin requires -StartBackend.' }
    if (-not $env:JAVA_HOME) {
        $taskCompiler = Get-Command javac -ErrorAction SilentlyContinue
        if ($taskCompiler) { $env:JAVA_HOME = Split-Path (Split-Path $taskCompiler.Source) }
        else {
            $taskBundled = Get-ChildItem (Join-Path $env:USERPROFILE '.vscode/extensions/redhat.java-*/jre/*/bin/javac.exe') -ErrorAction SilentlyContinue |
                Sort-Object FullName -Descending | Select-Object -First 1
            if ($taskBundled) { $env:JAVA_HOME = Split-Path (Split-Path $taskBundled.FullName) }
        }
    }
    if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin/javac.exe'))) {
        throw 'A JDK 17+ is required. Set JAVA_HOME before retrying.'
    }
    $taskJava = Join-Path $env:JAVA_HOME 'bin/java.exe'
    $taskSource = Join-Path $PSScriptRoot 'AivenConnectionCheck.java'
    if ($SelfTest) {
        & $taskJava $taskSource '--self-test'
        if ($LASTEXITCODE -ne 0) { throw 'Local safety checks failed.' }
        return
    }
    $taskConfigPath = Join-Path $taskRoot 'secrets/aiven-connection.json'
    $taskCaPath = Join-Path $taskRoot 'secrets/aiven-ca.pem'
    foreach ($taskFile in @($taskConfigPath, $taskCaPath)) {
        if (-not (Test-Path -LiteralPath $taskFile -PathType Leaf)) { throw 'Create secrets/aiven-connection.json and download secrets/aiven-ca.pem first.' }
    }
    try { $taskConfig = Get-Content -LiteralPath $taskConfigPath -Raw | ConvertFrom-Json }
    catch { throw 'The private connection file is not valid JSON. Its contents were not printed.' }
    if ($null -ne (Compare-Object @('host', 'port', 'database', 'username') @($taskConfig.PSObject.Properties.Name))) {
        throw 'Connection JSON must contain only host, port, database and username. Do not save a password or URI in it.'
    }
    $taskValues = @{
        TRISIKOL_AIVEN_CHECK_HOST = [string]$taskConfig.host
        TRISIKOL_AIVEN_CHECK_PORT = [string]$taskConfig.port
        TRISIKOL_AIVEN_CHECK_DATABASE = [string]$taskConfig.database
        TRISIKOL_AIVEN_CHECK_USERNAME = [string]$taskConfig.username
        TRISIKOL_AIVEN_CHECK_CA = $taskCaPath
        TRISIKOL_AIVEN_CHECK_ARTIFACTS = (Join-Path $taskRoot 'artifacts/aiven-setup')
        TRISIKOL_AIVEN_CHECK_PASSWORD = $null
        TRISIKOL_AIVEN_CHECK_BACKEND_JAR = (Join-Path $taskRoot 'trisikol-backend/target/trisikol-backend-0.0.1-SNAPSHOT.jar')
        TRISIKOL_ADMIN_MOBILE = $null
        TRISIKOL_ADMIN_PASSWORD = $null
        TRISIKOL_OWNER_ACTION = $OwnerAction
        TRISIKOL_OWNER_MOBILE = $null
        TRISIKOL_OWNER_NEW_PASSWORD = $null
    }
    foreach ($taskKey in $taskValues.Keys) {
        $taskSavedEnvironment[$taskKey] = [Environment]::GetEnvironmentVariable($taskKey, 'Process')
        [Environment]::SetEnvironmentVariable($taskKey, $taskValues[$taskKey], 'Process')
    }
    New-Item -ItemType Directory -Force -Path $taskValues.TRISIKOL_AIVEN_CHECK_ARTIFACTS | Out-Null
    $taskClasspathPath = Join-Path $taskValues.TRISIKOL_AIVEN_CHECK_ARTIFACTS 'runtime-classpath.txt'
    Push-Location (Join-Path $taskRoot 'trisikol-backend')
    try {
        $taskMavenArgs = @('-q', 'org.apache.maven.plugins:maven-dependency-plugin:3.9.0:build-classpath', '-DincludeScope=runtime', "-Dmdep.outputFile=$taskClasspathPath")
        if ($Offline) { $taskMavenArgs += '-o' }
        & ./mvnw.cmd @taskMavenArgs
        if ($LASTEXITCODE -ne 0) { throw 'Runtime dependency resolution failed. Retry without -Offline if this is the first setup.' }
        if ($StartBackend) {
            $taskBuildArgs = @('-q', 'package', '-DskipTests')
            if ($Offline) { $taskBuildArgs += '-o' }
            & ./mvnw.cmd @taskBuildArgs
            if ($LASTEXITCODE -ne 0) { throw 'Backend packaging failed. No cloud migration was attempted.' }
        }
        if ($OwnerAction) {
            $taskCompileArgs = @('-q', 'compile', '-DskipTests')
            if ($Offline) { $taskCompileArgs += '-o' }
            & ./mvnw.cmd @taskCompileArgs
            if ($LASTEXITCODE -ne 0) { throw 'Owner tool compilation failed. No cloud connection was attempted.' }
        }
    } finally { Pop-Location }
    $taskClasspath = (Get-Content -LiteralPath $taskClasspathPath -Raw).Trim()
    if ($OwnerAction) { $taskClasspath = (Join-Path $taskRoot 'trisikol-backend/target/classes') + [IO.Path]::PathSeparator + $taskClasspath }
    & $taskJava '--class-path' $taskClasspath $taskSource '--check-setup'
    if ($LASTEXITCODE -ne 0) { throw 'Fix the setup issue above before entering a database password.' }
    if ($CheckSetup) { return }
    if ($OwnerAction) {
        Write-Host "Database-owner operation: $OwnerAction. This uses your Aiven database credentials, not a public recovery endpoint."
        if ($OwnerAction -eq 'list-admins') { Write-Host 'Read-only administrator mobile/role listing. No passwords or hashes will be displayed.' }
        elseif ($OwnerAction -eq 'delete-unused-passenger') { Write-Host 'Exact-target unused passenger deletion only. No migrations, trip/history deletion or database reset. This cannot be undone without a backup.' }
        else { Write-Host 'After verified TLS, additive migrations may run. No database clean/reset or local H2 access will occur.' }
        if ($OwnerAction -eq 'delete-unused-passenger') {
            if ($Mobile -notmatch '^09[0-9]{9}$') { throw 'Specify the exact passenger mobile using -Mobile.' }
            Write-Host "Target passenger: $Mobile. Refuses accounts with quotes, trips, financial/audit history, managed test registration or other protected references."
            if ((Read-Host "Type DELETE UNUSED PASSENGER $Mobile to continue") -cne "DELETE UNUSED PASSENGER $Mobile") { throw 'Deletion cancelled. No cloud connection was attempted.' }
            $env:TRISIKOL_OWNER_MOBILE = $Mobile
        }
        if ($OwnerAction -eq 'reset-admin') {
            if (-not $Mobile) { $Mobile = Read-Host 'Existing ADMIN mobile (use ListAdmins first if unsure)' }
            if ($Mobile -notmatch '^09[0-9]{9}$') { throw 'Use the exact existing admin mobile: 11 digits starting with 09.' }
            $taskOwnerPassword = Read-Host 'NEW admin APP password (12+ characters)' -AsSecureString
            $taskOwnerConfirmation = Read-Host 'Confirm NEW admin APP password' -AsSecureString
            $taskOwnerPlain = ([Net.NetworkCredential]::new('', $taskOwnerPassword)).Password
            $taskOwnerConfirmPlain = ([Net.NetworkCredential]::new('', $taskOwnerConfirmation)).Password
            try {
                if ($taskOwnerPlain -cne $taskOwnerConfirmPlain) { throw 'Passwords did not match. No cloud connection was attempted.' }
                if ($taskOwnerPlain.Length -lt 12 -or [Text.Encoding]::UTF8.GetByteCount($taskOwnerPlain) -gt 72) { throw 'Use 12+ characters and at most 72 UTF-8 bytes.' }
                $taskOwnerApproval = Read-Host "Type RESET ADMIN $Mobile to reset only that existing admin and revoke its old sessions/codes"
                if ($taskOwnerApproval -cne "RESET ADMIN $Mobile") { throw 'Reset cancelled. No cloud connection was attempted.' }
                $env:TRISIKOL_OWNER_MOBILE = $Mobile
                $env:TRISIKOL_OWNER_NEW_PASSWORD = $taskOwnerPlain
            } finally { $taskOwnerPlain = $null; $taskOwnerConfirmPlain = $null }
        }
        if ($OwnerAction -eq 'setup-test-users') {
            Write-Host 'Creates managed ADMIN 09990000011, DRIVER 09990000012, PASSENGER 09990000013 only when missing.'
            Write-Host 'Random app passwords are printed once after commit. Reruns leave existing passwords unchanged.'
            if ((Read-Host 'Type CREATE TEST USERS to continue') -cne 'CREATE TEST USERS') { throw 'Test setup cancelled.' }
        }
        if ($OwnerAction -eq 'reset-test-passwords') {
            Write-Host 'This rotates only the three accounts registered by SetupTestUsers. Other accounts are untouched.'
            if ((Read-Host 'Type RESET TEST PASSWORDS to continue') -cne 'RESET TEST PASSWORDS') { throw 'Test password rotation cancelled.' }
        }
    } elseif ($StartBackend) {
        Write-Host 'Aiven desktop mode: local API http://127.0.0.1:8082; NOT a public deployment.'
        Write-Host 'After a read-only preflight, Flyway WILL create/update tables in Aiven trisikol.'
        Write-Host 'Demo fare/terminal seeds are included. No local H2 data will be copied or modified.'
        if ($BootstrapAdmin) {
            $taskAdminMobile = Read-Host 'First cloud admin mobile (synthetic 11-digit number starting with 09)'
            if ($taskAdminMobile -notmatch '^09[0-9]{9}$') { throw 'Use an 11-digit mobile starting with 09.' }
            $taskAdminPassword = Read-Host 'First cloud admin APP password (12+ characters; not the database password)' -AsSecureString
            $taskAdminPlain = ([Net.NetworkCredential]::new('', $taskAdminPassword)).Password
            try {
                if ($taskAdminPlain.Length -lt 12 -or [Text.Encoding]::UTF8.GetByteCount($taskAdminPlain) -gt 72) {
                    throw 'Admin app password must have 12+ characters and at most 72 UTF-8 bytes.'
                }
                $env:TRISIKOL_ADMIN_MOBILE = $taskAdminMobile
                $env:TRISIKOL_ADMIN_PASSWORD = $taskAdminPlain
            } finally { $taskAdminPlain = $null }
            Write-Host 'Bootstrap creates the first admin only; it never resets an existing admin password.'
        }
    } else {
        Write-Host 'This will make a read-only connection to your configured Aiven trisikol database.'
        Write-Host 'It will not start the app, run migrations, or create/change records.'
    }
    $taskPassword = Read-Host 'Aiven DATABASE password (hidden; not your Aiven account password)' -AsSecureString
    if ($taskPassword.Length -eq 0) { throw 'No password entered; connection cancelled.' }
    $env:TRISIKOL_AIVEN_CHECK_PASSWORD = ([Net.NetworkCredential]::new('', $taskPassword)).Password
    if ($OwnerAction) {
        & $taskJava '--class-path' $taskClasspath $taskSource '--owner-operation'
        if ($LASTEXITCODE -ne 0) { throw 'Owner operation failed. Review the safe error above. Do not bypass it by cleaning, promoting accounts or resetting the database.' }
    } elseif ($StartBackend) {
        & $taskJava '--class-path' $taskClasspath $taskSource '--start-backend'
        if ($LASTEXITCODE -ne 0) { throw 'Aiven backend startup/run failed. Review the error above; do not share passwords or full logs without reviewing them.' }
    } else {
        & $taskJava '--class-path' $taskClasspath $taskSource
        if ($LASTEXITCODE -ne 0) { throw 'The read-only connection did not pass. Use the safe error above; do not paste the password.' }
    }
} finally {
    foreach ($taskKey in $taskSavedEnvironment.Keys) {
        [Environment]::SetEnvironmentVariable($taskKey, $taskSavedEnvironment[$taskKey], 'Process')
    }
    if ($taskPassword) { $taskPassword.Dispose() }
    if ($taskAdminPassword) { $taskAdminPassword.Dispose() }
    if ($taskOwnerPassword) { $taskOwnerPassword.Dispose() }
    if ($taskOwnerConfirmation) { $taskOwnerConfirmation.Dispose() }
    $env:JAVA_HOME = $taskJavaHomeBefore
}
