param([switch]$BootstrapAdmin, [switch]$EnableEmail, [string]$PublicBaseUrl = 'http://127.0.0.1:5176')
$ErrorActionPreference = 'Stop'
$previous = @{}
foreach ($key in @('JAVA_HOME','NEON_HOST','NEON_DATABASE','NEON_ROLE','NEON_PASSWORD',
        'TRISIKOL_ADMIN_MOBILE','TRISIKOL_ADMIN_PASSWORD','TRISIKOL_EMAIL_ENABLED','TRISIKOL_EMAIL_FROM',
        'TRISIKOL_PUBLIC_BASE_URL','SMTP_HOST','SMTP_PORT','SMTP_USERNAME','SMTP_PASSWORD')) {
    $previous[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
}
try {
    if (-not $env:JAVA_HOME) {
        $compiler = Get-Command javac -ErrorAction SilentlyContinue
        if (-not $compiler) {
            $compiler = Get-ChildItem (Join-Path $env:USERPROFILE '.vscode/extensions/redhat.java-*/jre/*/bin/javac.exe') -ErrorAction SilentlyContinue |
                Sort-Object FullName -Descending | Select-Object -First 1
        }
        if ($compiler) {
            $path = if ($compiler.Source) { $compiler.Source } else { $compiler.FullName }
            $env:JAVA_HOME = Split-Path (Split-Path $path)
        }
    }
    if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to your JDK directory.' }
    $connection = $null
    foreach ($file in @('../.env.local','../.env')) {
        $path = Join-Path $PSScriptRoot $file
        if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { continue }
        $line = Get-Content -LiteralPath $path |
            Where-Object { $_ -match '^\s*DATABASE_URL_UNPOOLED\s*=' } | Select-Object -Last 1
        if ($line) {
            $value = ($line -replace '^\s*DATABASE_URL_UNPOOLED\s*=','').Trim().Trim('"', "'")
            if (-not [Uri]::TryCreate($value, [UriKind]::Absolute, [ref]$connection) -or
                $connection.Scheme -notin @('postgres','postgresql') -or
                $connection.UserInfo -notmatch '^[^:]+:.+$' -or $connection.Port -notin @(-1,5432)) {
                throw 'The linked Neon database URL is invalid. Pull the direct connection settings again.'
            }
            $login = $connection.UserInfo.Split(':', 2)
            $env:NEON_HOST = $connection.Host
            $env:NEON_DATABASE = [Uri]::UnescapeDataString($connection.AbsolutePath.TrimStart('/'))
            $env:NEON_ROLE = [Uri]::UnescapeDataString($login[0])
            $env:NEON_PASSWORD = [Uri]::UnescapeDataString($login[1])
            Write-Host 'Using the direct connection from the private Neon environment file.'
            break
        }
    }
    if (-not $connection) {
        $env:NEON_HOST = (Read-Host 'Neon direct hostname only').Trim().ToLowerInvariant()
        $env:NEON_DATABASE = (Read-Host 'Neon database name').Trim()
        $env:NEON_ROLE = (Read-Host 'Neon database role').Trim()
    }
    if ($env:NEON_HOST -notmatch '^ep-[a-z0-9-]+(\.[a-z0-9-]+)+\.neon\.tech$' -or
        $env:NEON_HOST -match '-pooler\.' -or $env:NEON_DATABASE -notmatch '^[a-zA-Z0-9_-]+$' -or
        $env:NEON_ROLE -notmatch '^[a-zA-Z0-9_-]+$') {
        throw 'Use the direct Neon hostname, database name and role from Connect. Turn off connection pooling.'
    }
    if (-not $connection) {
        $password = Read-Host 'Neon database password (hidden)' -AsSecureString
        try { $env:NEON_PASSWORD = [Net.NetworkCredential]::new('', $password).Password } finally { $password.Dispose() }
    }
    if (-not $env:NEON_PASSWORD) { throw 'A Neon database password is required.' }
    $env:TRISIKOL_ADMIN_MOBILE = ''
    $env:TRISIKOL_ADMIN_PASSWORD = ''
    if ($BootstrapAdmin) {
        $env:TRISIKOL_ADMIN_MOBILE = (Read-Host 'First admin mobile (11 digits starting with 09)').Trim()
        $password = Read-Host 'Choose the first admin app password (12 or more characters)' -AsSecureString
        try { $env:TRISIKOL_ADMIN_PASSWORD = [Net.NetworkCredential]::new('', $password).Password } finally { $password.Dispose() }
        if ($env:TRISIKOL_ADMIN_MOBILE -notmatch '^09[0-9]{9}$' -or $env:TRISIKOL_ADMIN_PASSWORD.Length -lt 12 -or
            [Text.Encoding]::UTF8.GetByteCount($env:TRISIKOL_ADMIN_PASSWORD) -gt 72) {
            throw 'Choose a valid admin mobile and a password with at least 12 characters and at most 72 UTF-8 bytes.'
        }
    }
    $env:TRISIKOL_EMAIL_ENABLED = 'false'
    if ($EnableEmail) {
        $origin = $null
        if (-not [Uri]::TryCreate($PublicBaseUrl, [UriKind]::Absolute, [ref]$origin) -or
            $origin.UserInfo -or $origin.Query -or $origin.Fragment -or $origin.AbsolutePath -ne '/' -or
            ($origin.Scheme -ne 'https' -and -not ($origin.Scheme -eq 'http' -and $origin.IsLoopback))) {
            throw 'Use an HTTPS frontend origin or a local loopback HTTP origin.'
        }
        $env:SMTP_USERNAME = (Read-Host 'Dedicated Gmail sender address').Trim()
        if ($env:SMTP_USERNAME -notmatch '^[a-zA-Z0-9._%+\-]+@gmail\.com$') { throw 'Use your dedicated Gmail address.' }
        $password = Read-Host 'Gmail app password (hidden)' -AsSecureString
        try { $env:SMTP_PASSWORD = [Net.NetworkCredential]::new('', $password).Password -replace '\s','' } finally { $password.Dispose() }
        if ($env:SMTP_PASSWORD -notmatch '^[A-Za-z0-9]{16}$') { throw 'Use the 16-character Gmail app password.' }
        $env:SMTP_HOST = 'smtp.gmail.com'
        $env:SMTP_PORT = '587'
        $env:TRISIKOL_EMAIL_FROM = $env:SMTP_USERNAME
        $env:TRISIKOL_PUBLIC_BASE_URL = $origin.GetLeftPart([UriPartial]::Authority)
        $env:TRISIKOL_EMAIL_ENABLED = 'true'
    }
    $profiles = if ($EnableEmail) { 'neon-desktop,email' } else { 'neon-desktop' }
    Push-Location (Join-Path $PSScriptRoot '../trisikol-backend')
    try {
        & .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=$profiles"
        if ($LASTEXITCODE -ne 0) { throw 'Neon backend startup failed. Review the local console without sharing credentials.' }
    } finally { Pop-Location }
} finally {
    foreach ($key in $previous.Keys) { [Environment]::SetEnvironmentVariable($key, $previous[$key], 'Process') }
}
