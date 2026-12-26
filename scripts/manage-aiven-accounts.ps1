param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('ListAdmins', 'ResetAdmin', 'SetupTestUsers', 'ResetTestPasswords', 'DeleteUnusedPassenger')][string]$Action,
    [string]$Mobile,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$taskActions = @{
    ListAdmins = 'list-admins'
    ResetAdmin = 'reset-admin'
    SetupTestUsers = 'setup-test-users'
    ResetTestPasswords = 'reset-test-passwords'
    DeleteUnusedPassenger = 'delete-unused-passenger'
}
& (Join-Path $PSScriptRoot 'test-aiven-connection.ps1') -OwnerAction $taskActions[$Action] -Mobile $Mobile -Offline:$Offline
