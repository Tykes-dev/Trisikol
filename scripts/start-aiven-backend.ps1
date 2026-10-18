param([switch]$BootstrapAdmin, [switch]$Offline)
# The shared helper builds the application, prompts privately, preflights TLS,
# and retains the temporary CA truststore only while the backend is running.
& (Join-Path $PSScriptRoot 'test-aiven-connection.ps1') -StartBackend -BootstrapAdmin:$BootstrapAdmin -Offline:$Offline
