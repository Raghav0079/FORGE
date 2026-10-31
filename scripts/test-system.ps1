[CmdletBinding()]
param(
    [string]$RepositoryRoot = "",
    [int]$BackendPort = 8080,
    [int]$CorePort = 9090,
    [int]$TimeoutSeconds = 60
)

$ErrorActionPreference = "Stop"
$results = [ordered]@{}
$processes = @()

function Write-Check {
    param([string]$Name, [bool]$Passed, [string]$Detail = "")
    $results[$Name] = $Passed
    if ($Passed) {
        Write-Host "[PASS] $Name $Detail" -ForegroundColor Green
    } else {
        Write-Host "[FAIL] $Name $Detail" -ForegroundColor Red
    }
}

function Wait-Port {
    param([string]$HostName, [int]$Port, [int]$Seconds = $TimeoutSeconds)
    $deadline = (Get-Date).AddSeconds($Seconds)
    do {
        try {
            $client = [System.Net.Sockets.TcpClient]::new()
            $connect = $client.BeginConnect($HostName, $Port, $null, $null)
            if ($connect.AsyncWaitHandle.WaitOne(500) -and $client.Connected) {
                $client.EndConnect($connect)
                $client.Close()
                return $true
            }
            $client.Close()
        } catch { }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return $false
}

function Invoke-JsonChecked {
    param([string]$Method, [string]$Uri, [object]$Body = $null)
    $params = @{ Method = $Method; Uri = $Uri; ErrorAction = "Stop" }
    if ($null -ne $Body) {
        $params.ContentType = "application/json"
        $params.Body = ($Body | ConvertTo-Json -Depth 5)
    }
    return Invoke-RestMethod @params
}

function Stop-TestProcesses {
    foreach ($process in $processes) {
        if ($process -and -not $process.HasExited) {
            Stop-Process -Id $process.Id -Force
        }
    }
}

try {
    if ([string]::IsNullOrWhiteSpace($RepositoryRoot)) {
        $RepositoryRoot = Split-Path -Parent $PSScriptRoot
    }
    Set-Location $RepositoryRoot
    Write-Host "FORGE end-to-end health check" -ForegroundColor Cyan

    $postgres = Wait-Port "localhost" 5432 5
    $psqlAvailable = [bool](Get-Command psql -ErrorAction SilentlyContinue)
    $databaseAccessible = $false
    if ($postgres -and $psqlAvailable) {
        $oldPassword = $env:PGPASSWORD
        if (-not $env:PGPASSWORD) {
            Write-Host "[WARN] Set PGPASSWORD to check database credentials." -ForegroundColor Yellow
        }
        try {
            & psql -w -h localhost -U postgres -d forge_db -c "SELECT 1;" *> $null
            $databaseAccessible = ($LASTEXITCODE -eq 0)
        } finally {
            $env:PGPASSWORD = $oldPassword
        }
    }
    Write-Check "PostgreSQL listening" $postgres
    Write-Check "forge_db accessible" $databaseAccessible "($(if ($psqlAvailable) { 'psql checked' } else { 'psql not installed' }))"
    if (-not $postgres -or -not $databaseAccessible) { throw "PostgreSQL prerequisites failed." }

    $corePath = Join-Path $RepositoryRoot "core\build\forge_core.exe"
    if (-not (Test-Path $corePath)) { $corePath = Join-Path $RepositoryRoot "core\build\Release\forge_core.exe" }
    if (-not (Test-Path $corePath)) { throw "Build forge_core.exe before running this script." }
    $coreLog = Join-Path $RepositoryRoot "core\build\system-test-core.log"
    $coreErrorLog = Join-Path $RepositoryRoot "core\build\system-test-core-error.log"
    $core = Start-Process -FilePath $corePath -ArgumentList "$CorePort 4" `
        -WorkingDirectory (Split-Path $corePath) -RedirectStandardOutput $coreLog `
        -RedirectStandardError $coreErrorLog -PassThru -WindowStyle Hidden
    $processes += $core
    $coreReady = Wait-Port "localhost" $CorePort
    Write-Check "C++ core socket" $coreReady "port $CorePort"
    if (-not $coreReady) { throw "C++ core did not open its socket." }

    $backendLog = Join-Path $RepositoryRoot "backend\system-test-backend.log"
    $backendErrorLog = Join-Path $RepositoryRoot "backend\system-test-backend-error.log"
    $backend = Start-Process -FilePath (Join-Path $RepositoryRoot "backend\mvnw.cmd") `
        -ArgumentList "spring-boot:run" -WorkingDirectory (Join-Path $RepositoryRoot "backend") `
        -RedirectStandardOutput $backendLog -RedirectStandardError $backendErrorLog `
        -PassThru -WindowStyle Hidden
    $processes += $backend
    $health = $false
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    do {
        try {
            $response = Invoke-RestMethod "http://localhost:$BackendPort/actuator/health"
            $health = ($response.status -eq "UP")
        } catch { Start-Sleep -Milliseconds 500 }
    } while (-not $health -and (Get-Date) -lt $deadline)
    Write-Check "Spring Boot actuator" $health
    if (-not $health) { throw "Spring Boot did not report UP." }

    $suffix = [Guid]::NewGuid().ToString("N").Substring(0, 8)
    $user = Invoke-WebRequest -Method Post -Uri "http://localhost:$BackendPort/api/users" `
        -ContentType "application/json" -Body (@{
            username = "e2e_$suffix"; email = "e2e_$suffix@example.com"
            password = "password-123"; role = "USER"
        } | ConvertTo-Json)
    $userBody = $user.Content | ConvertFrom-Json
    Write-Check "POST /api/users" ($user.StatusCode -eq 201 -and $null -ne [Guid]$userBody.id)
    if ($user.StatusCode -ne 201) { throw "User creation failed." }

    $task = Invoke-JsonChecked POST "http://localhost:$BackendPort/api/tasks" @{
        name = "system health task"; description = "E2E"; payload = "{}"
        priority = 5; executionTime = 100; schedulingAlgorithm = "ROUND_ROBIN"
    }
    Write-Check "POST /api/tasks" ($task.status -eq "CREATED" -and $null -ne [Guid]$task.id)
    if ($task.status -ne "CREATED") { throw "Task was not created." }

    # The backend contract is POST /queue (not PUT).
    $queued = Invoke-JsonChecked POST "http://localhost:$BackendPort/api/tasks/$($task.id)/queue"
    Write-Check "POST /api/tasks/{id}/queue" ($queued.status -eq "QUEUED")
    if ($queued.status -ne "QUEUED") { throw "Task was not queued." }

    $completed = $null
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    do {
        Start-Sleep -Milliseconds 250
        try { $completed = Invoke-JsonChecked GET "http://localhost:$BackendPort/api/tasks/$($task.id)" } catch { }
    } while (($null -eq $completed -or $completed.status -ne "COMPLETED") -and (Get-Date) -lt $deadline)
    Write-Check "C++ completion persisted" ($null -ne $completed -and $completed.status -eq "COMPLETED")
    if ($null -eq $completed -or $completed.status -ne "COMPLETED") { throw "Task did not complete." }

    $executions = Invoke-JsonChecked GET "http://localhost:$BackendPort/api/tasks/$($task.id)/executions"
    $execution = @($executions) | Select-Object -First 1
    $metricsValid = $null -ne $execution -and $execution.status -eq "COMPLETED" `
        -and $null -ne $execution.waitingTimeMs -and $null -ne $execution.turnaroundTimeMs
    Write-Check "Execution metrics persisted" $metricsValid
    if (-not $metricsValid) { throw "Execution metrics are incomplete." }
}
catch {
    Write-Host "[ERROR] $($_.Exception.Message)" -ForegroundColor Red
}
finally {
    Stop-TestProcesses
    Write-Host "`nSummary" -ForegroundColor Cyan
    foreach ($entry in $results.GetEnumerator()) {
        Write-Host ("{0}: {1}" -f $entry.Key, $(if ($entry.Value) { "PASS" } else { "FAIL" }))
    }
    if ($results.Count -eq 0 -or @($results.Values | Where-Object { -not $_ }).Count -gt 0) {
        exit 1
    }
}
