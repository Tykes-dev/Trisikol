param(
    [ValidatePattern('^09[0-9]{9}$')][string]$AdminMobile = '09990000011',
    [ValidateSet(8081,8082)][int]$ApiPort = 8082,
    [switch]$IsolatedFixture,
    # Optional: reverses the two demo pins for the app trip to exercise pickup charging.
    [switch]$RemotePickup,
    # Optional local-test callback; never accepted for a cloud run.
    [scriptblock]$RestartFixture
)
$ErrorActionPreference = 'Stop'
if ($IsolatedFixture -and $ApiPort -ne 8081) { throw 'Isolated fixture mode requires port 8081.' }
if (-not $IsolatedFixture -and $ApiPort -ne 8082) { throw 'Cloud checks require port 8082.' }
if ($RestartFixture -and -not $IsolatedFixture) { throw 'Cloud restarts must be performed explicitly by the owner.' }
$taskBase = "http://127.0.0.1:$ApiPort/api"
$taskRun = [Guid]::NewGuid().ToString('N').Substring(0,12)
$taskRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$taskFolder = Join-Path $taskRoot 'artifacts/cloud-e2e'
$taskReportPath = Join-Path $taskFolder "$taskRun.json"
$taskSecrets = @{}
$taskAdminSecret = $null
$taskChecks = New-Object 'System.Collections.Generic.List[string]'
$taskSessions = @{}
$taskState = @{schemaVersion=2;runId=$taskRun;environment=$(if($IsolatedFixture){'ISOLATED_H2'}else{'AIVEN_MYSQL'});remotePickupTested=[bool]$RemotePickup;restartVerified=$false;status='STARTED'}

function Invoke-E2eApi {
    param([string]$User, [string]$Method, [string]$Path, $Body, [int]$Expected = 200, [switch]$WithoutCsrf)
    $taskSession = $taskSessions[$User]
    if (-not $taskSession) { throw 'Missing test session.' }
    $taskHeaders = @{}
    if ($Method -ne 'GET' -and -not $WithoutCsrf) {
        $taskToken = Invoke-E2eApi $User GET '/auth/csrf'
        $taskHeaders[$taskToken.headerName] = $taskToken.token
    }
    $taskRequest = @{Uri="$taskBase$Path";Method=$Method;WebSession=$taskSession;Headers=$taskHeaders;UseBasicParsing=$true;TimeoutSec=30;ErrorAction='Stop'}
    # Explicit JSON also for bodyless mutations: Windows PowerShell otherwise uses a
    # form content type, which can consume CSRF parsing differently across versions.
    if ($Method -ne 'GET') { $taskRequest.ContentType='application/json' }
    if ($null -ne $Body) {
        if ($Path -eq '/auth/login') { $taskRequest.ContentType='application/x-www-form-urlencoded'; $taskRequest.Body=$Body }
        else { $taskRequest.ContentType='application/json'; $taskRequest.Body=($Body | ConvertTo-Json -Depth 12 -Compress) }
    }
    try { $taskResponse = Invoke-WebRequest @taskRequest }
    catch {
        $taskStatus = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 0 }
        if ($taskStatus -eq $Expected) { return }
        throw "$User $Method $Path failed with HTTP $taskStatus (expected $Expected). No response body, password or cookie was logged."
    }
    if ([int]$taskResponse.StatusCode -ne $Expected) { throw "Unexpected status for $User $Method $Path." }
    if ($taskResponse.Content) { return ($taskResponse.Content | ConvertFrom-Json) }
}
function New-E2eSession([string]$User) { $taskSessions[$User] = New-Object Microsoft.PowerShell.Commands.WebRequestSession }
function New-E2ePassword {
    $taskBytes = New-Object byte[] 18; $taskRng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $taskRng.GetBytes($taskBytes); return ('E2e-' + [Convert]::ToBase64String($taskBytes) + '!') }
    finally { $taskRng.Dispose(); [Array]::Clear($taskBytes,0,$taskBytes.Length) }
}
function Assert-E2e([bool]$Condition,[string]$Message) { if (-not $Condition) { throw $Message } }
function Pass-E2e([string]$Message) { $taskChecks.Add($Message); Write-Host "PASS: $Message" }
function Save-E2eReport {
    New-Item -ItemType Directory -Force -Path $taskFolder | Out-Null
    $taskState.checks = @($taskChecks.ToArray())
    $taskState | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $taskReportPath -Encoding UTF8
}
function Login-E2e([string]$User,[string]$Mobile) {
    Invoke-E2eApi $User POST '/auth/login' @{mobile=$Mobile;password=$taskSecrets[$User]} -Expected 204
}
function Join-E2e {
    $null = Invoke-E2eApi driver POST '/driver/queue/join' $null
}
function Complete-E2e([long]$RideId,[bool]$Accept) {
    if ($Accept) { $null = Invoke-E2eApi driver POST "/driver/rides/$RideId/accept" $null }
    $null = Invoke-E2eApi driver POST "/driver/rides/$RideId/start" $null
    $taskDone = Invoke-E2eApi driver POST "/driver/rides/$RideId/complete" $null
    Assert-E2e ($taskDone.status -eq 'COMPLETED') 'Trip did not complete.'
    $null = Invoke-E2eApi driver POST "/driver/rides/$RideId/complete" $null
    return $taskDone
}
function Check-E2eSaved {
    $taskAppReceipt = Invoke-E2eApi passenger GET "/passenger/rides/$($taskState.appRideId)/receipt"
    $taskWalkReceipt = Invoke-E2eApi driver GET "/driver/rides/$($taskState.walkRideId)/receipt"
    Assert-E2e ([decimal]$taskAppReceipt.cashCollected -eq [decimal]$taskState.appCash) 'App receipt cash changed.'
    Assert-E2e ([decimal]$taskWalkReceipt.cashCollected -eq [decimal]$taskState.walkCash) 'Walk-in receipt cash changed.'
    Assert-E2e ([decimal]$taskWalkReceipt.platformFeesDue -eq 0) 'Walk-in unexpectedly charged an app fee.'
    foreach ($taskField in @('appServiceFee','pickupFee','pickupDistanceKm','driverNet')) {
        Assert-E2e ($null -ne $taskAppReceipt.$taskField) "App receipt missing $taskField; restart the current backend."
        Assert-E2e ([decimal]$taskAppReceipt.$taskField -eq [decimal]$taskState[$taskField]) "Saved receipt $taskField changed."
    }
    Assert-E2e ([decimal]$taskAppReceipt.platformFeesDue -eq ([decimal]$taskState.appServiceFee + [decimal]$taskState.pickupFee)) 'Platform fees do not equal the two fee components.'
    Assert-E2e ([decimal]$taskAppReceipt.cashCollected -eq ([decimal]$taskAppReceipt.driverNet + [decimal]$taskAppReceipt.platformFeesDue)) 'App cash does not reconcile with driver earnings and platform fees.'
    Assert-E2e ($null -ne $taskWalkReceipt.pickupFee -and [decimal]$taskWalkReceipt.pickupFee -eq 0) 'Walk-in pickup fee must be recorded as zero.'
    $taskDriver = Invoke-E2eApi driver GET '/driver/state'
    Assert-E2e (@($taskDriver.ledger).Count -eq 2) 'Expected exactly two fixture ledger entries; duplicate completion or missing entry.'
    Assert-E2e ([decimal]$taskDriver.cashCollected -eq ([decimal]$taskState.appCash + [decimal]$taskState.walkCash)) 'Driver cash totals disagree.'
    $taskToday = [DateTimeOffset]::UtcNow.ToOffset([TimeSpan]::FromHours(8)).ToString('yyyy-MM-dd')
    $taskReport = Invoke-E2eApi admin GET "/admin/reports?from=$($taskState.fromDate)&to=$taskToday&terminalId=$($taskState.terminalId)"
    Assert-E2e ([int]$taskReport.totals.completedTrips -eq 2) 'Admin report must count two completed trips, excluding cancellation.'
    Assert-E2e ([decimal]$taskReport.totals.cashCollected -eq [decimal]$taskDriver.cashCollected) 'Admin and driver cash totals disagree.'
    Assert-E2e ([decimal]$taskReport.totals.driverNet -eq [decimal]$taskDriver.netEarnings) 'Admin and driver net totals disagree.'
    Assert-E2e ([decimal]$taskReport.totals.platformFeesDue -eq [decimal]$taskDriver.platformDue) 'Admin and driver fee totals disagree.'
    Assert-E2e ($null -ne $taskReport.totals.appServiceFees -and [decimal]$taskReport.totals.appServiceFees -eq [decimal]$taskState.appServiceFee) 'Report app-fee component disagrees.'
    Assert-E2e ($null -ne $taskReport.totals.pickupFees -and [decimal]$taskReport.totals.pickupFees -eq [decimal]$taskState.pickupFee) 'Report pickup-fee component disagrees.'
    $taskRating = Invoke-E2eApi passenger POST "/passenger/rides/$($taskState.appRideId)/rating" @{stars=5;skipped=$false}
    Assert-E2e ($taskRating.stars -eq 5 -and -not $taskRating.skipped) 'Saved rating did not survive or changed.'
    $taskPending = @(Invoke-E2eApi passenger GET '/passenger/ratings/pending')
    Assert-E2e ($taskPending.Count -eq 0) 'An already rated trip prompted again.'
    $taskHistory = @(Invoke-E2eApi passenger GET '/passenger/rides')
    Assert-E2e (@($taskHistory | Where-Object { $_.id -eq $taskState.cancelledRideId -and $_.status -eq 'CANCELLED' }).Count -eq 1) 'Cancelled trip was not retained.'
    $taskNotes = Invoke-E2eApi passenger GET '/notifications'
    Assert-E2e ($null -ne $taskNotes) 'Saved notifications unavailable.'
}

try {
    Write-Host 'This test creates a new synthetic TODA, driver, passenger, two completed cash trips and one cancelled trip.'
    Write-Host 'It leaves clearly labelled synthetic records and changes no existing driver/profile/fare.'
    if ($IsolatedFixture) { Write-Host 'ISOLATED H2: deterministic test routing; no external routing requests.' }
    else { Write-Host 'AIVEN: real route requests using ONLY the approved demo pins.' }
    if ($RemotePickup) { Write-Host 'REMOTE PICKUP: app trip uses 15.22,120.56 -> 15.21608,120.549433, with terminal-to-pickup routing in the opposite direction. This sends both directions to the routing provider in cloud mode.' }
    if ((Read-Host 'Type RUN CLOUD TEST (or RUN FIXTURE TEST in isolated mode) to continue') -cne $(if($IsolatedFixture){'RUN FIXTURE TEST'}else{'RUN CLOUD TEST'})) { throw 'Test cancelled.' }
    $taskAdminSecret = Read-Host 'Test admin APP password (not the Aiven database password)' -AsSecureString
    $taskSecrets.admin = ([Net.NetworkCredential]::new('',$taskAdminSecret)).Password
    New-E2eSession admin; Login-E2e admin $AdminMobile
    $taskAdmin = Invoke-E2eApi admin GET '/auth/me'
    Assert-E2e ($taskAdmin.role -eq 'ADMIN') 'An administrator app account is required.'
    $taskRuntime = Invoke-E2eApi admin GET '/auth/runtime'
    if ($IsolatedFixture) { Assert-E2e ($taskRuntime.databaseEngine -eq 'H2' -and -not $taskRuntime.cloudDatabase) 'Fixture mode requires H2.' }
    else { Assert-E2e ($taskRuntime.databaseEngine -eq 'MySQL' -and $taskRuntime.cloudDatabase) 'The API is not using verified Aiven MySQL. Restart using the current Aiven launcher.' }
    $taskState.beforeInstance = $taskRuntime.instanceId
    $taskState.fromDate = [DateTimeOffset]::UtcNow.ToOffset([TimeSpan]::FromHours(8)).ToString('yyyy-MM-dd')
    $taskCurrentPolicy = Invoke-E2eApi admin GET '/fares/current'
    foreach ($taskField in @('pickupFeeRate','pickupFeeStepKm','pickupFreeKm')) {
        Assert-E2e ($null -ne $taskCurrentPolicy.$taskField) 'The backend predates pickup-fee support. Restart current code before creating cloud test records.'
    }
    Pass-E2e 'Authenticated admin and runtime database identity'
    $taskTerminal = Invoke-E2eApi admin POST '/admin/terminals' @{name="E2E $taskRun";latitude=15.21608;longitude=120.549433} -Expected 201
    $taskState.terminalId = $taskTerminal.id
    Assert-E2e (-not $taskTerminal.locationRequired) 'This runner requires desktop test mode; it does not fabricate physical GPS presence.'
    # Revise only this newly created synthetic terminal; never rely on real operator prices.
    $taskPolicyInput = @{terminalId=$taskTerminal.id;baseFare=40;baseDistanceKm=1;extraFarePerKm=10;appServiceFeePerKm=1;pickupFeeRate=1;pickupFeeStepKm=0.5;pickupFreeKm=0.1;changeReason="Synthetic E2E policy $taskRun"}
    $null = Invoke-E2eApi admin POST '/admin/fare-policies' $taskPolicyInput -Expected 201
    $taskSecrets.driver = New-E2ePassword; $taskSecrets.passenger = New-E2ePassword
    $taskDriverMobile = '09' + (Get-Random -Minimum 100000000 -Maximum 1000000000)
    $taskPassengerMobile = '09' + (Get-Random -Minimum 100000000 -Maximum 1000000000)
    while ($taskPassengerMobile -eq $taskDriverMobile) { $taskPassengerMobile = '09' + (Get-Random -Minimum 100000000 -Maximum 1000000000) }
    $taskDriver = Invoke-E2eApi admin POST '/admin/drivers' @{name="E2E driver $taskRun";mobile=$taskDriverMobile;password=$taskSecrets.driver} -Expected 201
    $taskState.driverId = $taskDriver.id
    $null = Invoke-E2eApi admin PUT "/admin/drivers/$($taskDriver.id)/vehicle" @{enabled=$true;bodyNumber="TEST-$taskRun";plateNumber="DEMO-$taskRun";vehicleModel='E2E synthetic tricycle';terminalId=$taskTerminal.id}
    New-E2eSession passenger
    Invoke-E2eApi passenger POST '/auth/register' @{name='CSRF negative fixture';mobile=$taskPassengerMobile;password=$taskSecrets.passenger} -Expected 403 -WithoutCsrf
    $taskPassenger = Invoke-E2eApi passenger POST '/auth/register' @{name="E2E passenger $taskRun";mobile=$taskPassengerMobile;password=$taskSecrets.passenger} -Expected 201
    $taskState.passengerId = $taskPassenger.id
    New-E2eSession driver; Login-E2e driver $taskDriverMobile; Login-E2e passenger $taskPassengerMobile
    Invoke-E2eApi passenger GET '/admin/profile' $null -Expected 403
    Invoke-E2eApi driver GET '/admin/profile' $null -Expected 403
    Invoke-E2eApi passenger GET '/driver/profile' $null -Expected 403
    Pass-E2e 'Fresh role accounts, driver setup, CSRF and role boundaries'
    $taskInput = @{terminalId=$taskTerminal.id;pickup=@{lat=15.21608;lng=120.549433};dropoff=@{lat=15.22;lng=120.56};pickupLabel='E2E demo pickup';dropoffLabel='E2E demo drop-off';category='REGULAR'}
    $taskAppInput = $taskInput.Clone()
    if ($RemotePickup) { $taskAppInput.pickup=$taskInput.dropoff; $taskAppInput.dropoff=$taskInput.pickup }
    Join-E2e
    $taskQuote = Invoke-E2eApi passenger POST '/passenger/quotes' $taskAppInput -Expected 201
    Assert-E2e ($null -ne $taskQuote.pickupFee -and $null -ne $taskQuote.pickupDistanceKm) 'Pickup-fee fields missing; restart the current backend.'
    $taskExpectedPickup = [Math]::Ceiling([Math]::Max([decimal]0, ([decimal]$taskQuote.pickupDistanceKm - [decimal]0.1)) / [decimal]0.5)
    Assert-E2e ([decimal]$taskQuote.pickupFee -eq $taskExpectedPickup) 'Pickup fee does not match the free allowance and billing step.'
    if ($RemotePickup) { Assert-E2e ([decimal]$taskQuote.pickupFee -gt 0) 'Remote fixture pickup must exercise a nonzero fee.' }
    else { Assert-E2e ([decimal]$taskQuote.pickupFee -eq 0) 'Terminal pickup should be free.' }
    $taskState.appServiceFee=[decimal]$taskQuote.serviceFee; $taskState.pickupFee=[decimal]$taskQuote.pickupFee
    $taskState.pickupDistanceKm=[decimal]$taskQuote.pickupDistanceKm; $taskState.driverNet=[decimal]$taskQuote.matrixFare
    # Change only this fixture's policy after quoting. The accepted trip/receipt must retain the old prices.
    $taskPolicyInput.pickupFeeRate=2; $taskPolicyInput.appServiceFeePerKm=2
    $taskPolicyInput.changeReason="Synthetic E2E snapshot revision $taskRun"
    $null = Invoke-E2eApi admin POST '/admin/fare-policies' $taskPolicyInput -Expected 201
    $taskRide = Invoke-E2eApi passenger POST '/passenger/rides' @{quoteId=$taskQuote.quoteId} -Expected 201
    Assert-E2e ($taskRide.status -eq 'OFFERED' -and $taskRide.driver.id -eq $taskDriver.id) 'FIFO did not offer the fixture driver.'
    $taskDuplicate = Invoke-E2eApi passenger POST '/passenger/rides' @{quoteId=$taskQuote.quoteId} -Expected 201
    Assert-E2e ($taskDuplicate.id -eq $taskRide.id) 'Repeated booking was not idempotent.'
    $taskApp = Complete-E2e $taskRide.id $true
    Assert-E2e ([decimal]$taskApp.fare.totalFare -eq [decimal]$taskQuote.totalFare -and $taskApp.fare.policyId -eq $taskQuote.policyId) 'Policy revision changed the saved quote price or policy snapshot.'
    $taskState.appRideId=$taskApp.id; $taskState.appCash=[decimal]$taskApp.fare.totalFare
    $taskAdminReceipt = Invoke-E2eApi admin GET "/admin/rides/$($taskApp.id)/receipt"
    Assert-E2e ([decimal]$taskAdminReceipt.cashCollected -eq $taskState.appCash) 'Admin receipt differs from saved fare.'
    Pass-E2e 'Server fare quote, queued dispatch, acceptance/start/completion and idempotency'
    $taskPending = @(Invoke-E2eApi passenger GET '/passenger/ratings/pending')
    Assert-E2e ($taskPending.Count -eq 1 -and $taskPending[0].rideId -eq $taskApp.id) 'Completed trip is missing its passenger rating prompt.'
    Invoke-E2eApi driver POST "/passenger/rides/$($taskApp.id)/rating" @{stars=5;skipped=$false} -Expected 403
    Invoke-E2eApi passenger POST "/passenger/rides/$($taskApp.id)/rating" @{stars=6;skipped=$false} -Expected 400
    $taskRating = Invoke-E2eApi passenger POST "/passenger/rides/$($taskApp.id)/rating" @{stars=5;skipped=$false}
    Assert-E2e ($taskRating.stars -eq 5 -and -not $taskRating.skipped) 'Passenger rating was not saved.'
    Invoke-E2eApi passenger POST "/passenger/rides/$($taskApp.id)/rating" @{stars=4;skipped=$false} -Expected 409
    Pass-E2e 'Rating prompt, valid stars, driver-role denial and immutable saved feedback'
    Join-E2e
    $taskWalkQuote = Invoke-E2eApi driver POST '/driver/walk-in-quotes' $taskInput -Expected 201
    Assert-E2e ([decimal]$taskWalkQuote.serviceFee -eq 0) 'Walk-in service fee is not zero.'
    $taskWalk = Invoke-E2eApi driver POST '/driver/walk-ins' @{quoteId=$taskWalkQuote.quoteId} -Expected 201
    $taskWalkDone = Complete-E2e $taskWalk.id $false
    $taskState.walkRideId=$taskWalkDone.id; $taskState.walkCash=[decimal]$taskWalkDone.fare.totalFare
    $taskCancelQuote = Invoke-E2eApi passenger POST '/passenger/quotes' $taskInput -Expected 201
    $taskCancelRide = Invoke-E2eApi passenger POST '/passenger/rides' @{quoteId=$taskCancelQuote.quoteId} -Expected 201
    $null = Invoke-E2eApi passenger POST "/passenger/rides/$($taskCancelRide.id)/cancel" $null
    $taskState.cancelledRideId=$taskCancelRide.id
    Invoke-E2eApi passenger POST "/passenger/rides/$($taskCancelRide.id)/rating" @{stars=5;skipped=$false} -Expected 409
    Check-E2eSaved
    Pass-E2e 'Fee-free walk-in, cancellation, separate platform fees, driver earnings, receipts, reports and saved ratings'
    $taskState.status='BEFORE_RESTART_PASSED'; Save-E2eReport
    Write-Host 'Before-restart checks passed. Keep THIS test terminal open; credentials are held only in memory.'
    if ($RestartFixture) { & $RestartFixture }
    else {
        Write-Host 'In the BACKEND terminal: Ctrl+C, then .\scripts\start-aiven-backend.ps1 (without BootstrapAdmin). Enter the DB password there and wait for startup.'
        if ((Read-Host 'After the backend is running again, type RESTARTED here') -cne 'RESTARTED') { throw 'Restart verification cancelled. Before-restart evidence was retained.' }
    }
    Invoke-E2eApi admin GET '/auth/me' $null -Expected 401
    New-E2eSession admin; New-E2eSession driver; New-E2eSession passenger
    Login-E2e admin $AdminMobile; Login-E2e driver $taskDriverMobile; Login-E2e passenger $taskPassengerMobile
    $taskAfter = Invoke-E2eApi admin GET '/auth/runtime'
    Assert-E2e ($taskAfter.instanceId -ne $taskState.beforeInstance) 'No actual backend restart was detected.'
    Assert-E2e ($taskAfter.cloudDatabase -eq $taskRuntime.cloudDatabase -and $taskAfter.databaseEngine -eq $taskRuntime.databaseEngine) 'Database environment changed during restart.'
    Check-E2eSaved
    Pass-E2e 'Actual backend restart, old-session expiry, role logins and persisted receipts/reports/ledger'
    $taskState.afterInstance=$taskAfter.instanceId; $taskState.restartVerified=$true; $taskState.status='PASSED'; Save-E2eReport
    Write-Host "Full end-to-end check PASSED. Evidence: $taskReportPath"
} catch {
    $taskState.status='FAILED'; $taskState.failure=$_.Exception.Message; Save-E2eReport
    throw
} finally {
    foreach ($taskUser in @('admin','driver','passenger')) {
        if ($taskSessions[$taskUser]) { try { Invoke-E2eApi $taskUser POST '/auth/logout' $null -Expected 204 } catch { } }
    }
    $taskSecrets.Clear(); $taskSessions.Clear()
    if ($taskAdminSecret) { $taskAdminSecret.Dispose() }
}
