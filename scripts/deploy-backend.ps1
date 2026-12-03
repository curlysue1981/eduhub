# scripts/deploy-backend.ps1 - deploy (replace) or roll back the backend jar on the staging PC.
# Windows PowerShell 5.1 or later. Used by .github/workflows/deploy-backend.yml and by people following the runbook.
#
# Usage:
#   .\scripts\deploy-backend.ps1 -Root <BACKEND_ROOT> -Jar <eduhub-<version>.jar>   deploy a new version
#   .\scripts\deploy-backend.ps1 -Root <BACKEND_ROOT> -Rollback                     back to the previous version (one step only)
#   .\scripts\deploy-backend.ps1 -Root <BACKEND_ROOT> -Version <version>            a kept version (two or more steps back)
#
# The backend runs as the Task Scheduler task EduHubBackend (registered once by register-backend-task.ps1),
# which runs <Root>\current.jar with working directory <Root>.
#
# Staging secrets: when EDUHUB_JWT_SECRET is set in the environment (the deploy workflow passes the
# "staging" environment secrets), the script writes <Root>\config\application.properties from
# EDUHUB_DB_URL, EDUHUB_DB_USERNAME, EDUHUB_DB_PASSWORD, EDUHUB_JWT_SECRET, EDUHUB_WEB_ROOT.
# Otherwise the existing file is kept (manual runbook runs).
#
# KEEP THIS FILE ASCII ONLY (comments too). Windows PowerShell 5.1 reads BOM-less files as the
# system code page (CP949 on Korean Windows); a Korean comment can swallow the next line of code.
param(
    [Parameter(Mandatory = $true)][string]$Root,
    [string]$Jar,
    [switch]$Rollback,
    [string]$Version,
    [string]$TaskName = 'EduHubBackend',
    [string]$HealthUrl = 'http://localhost:8080/api/health',
    [int]$Keep = 5
)
$ErrorActionPreference = 'Stop'
$releases = Join-Path $Root 'releases'
$current = Join-Path $Root 'current.jar'
$cfg = Join-Path $Root 'config\application.properties'
New-Item -ItemType Directory -Force -Path $releases, (Join-Path $Root 'logs'), (Join-Path $Root 'config') | Out-Null

function Read-Mark([string]$Name) {
    $f = Join-Path $Root $Name
    if (Test-Path $f) { (Get-Content $f -Raw).Trim() } else { '' }
}
function Write-Mark([string]$Name, [string]$Value) {
    $f = Join-Path $Root $Name
    if ($Value) { Set-Content -Path $f -Value $Value -Encoding ASCII } elseif (Test-Path $f) { Remove-Item $f }
}
function Release-Path([string]$Ver) { Join-Path $releases "eduhub-$Ver.jar" }
function Test-Up {
    try { (Invoke-WebRequest -UseBasicParsing -TimeoutSec 3 $HealthUrl).StatusCode -eq 200 } catch { $false }
}
function Log([string]$Text) {
    Add-Content -Path (Join-Path $Root 'deploy-history.log') -Value "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') $Text" -Encoding ASCII
    Write-Host $Text
}

# Write staging secrets to <Root>\config\application.properties. Spring Boot reads it because the task's
# working directory is <Root>, and it fills ${EDUHUB_DB_URL} etc. in application-staging.yml.
function Write-Config {
    if (-not $env:EDUHUB_JWT_SECRET) { return }
    if (Test-Path $cfg) { Copy-Item $cfg "$cfg.prev" -Force }   # restored if the new version fails
    # Only keys that have a value (an empty value would override and break startup).
    # Backslashes are escaped for the properties format (paths like D:\staging\web).
    $lines = foreach ($k in 'EDUHUB_DB_URL', 'EDUHUB_DB_USERNAME', 'EDUHUB_DB_PASSWORD', 'EDUHUB_JWT_SECRET', 'EDUHUB_WEB_ROOT') {
        $v = [Environment]::GetEnvironmentVariable($k)
        if ($v) { "$k=$($v -replace '\\', '\\')" }
    }
    # UTF-8 WITHOUT BOM. Set-Content -Encoding UTF8 in PowerShell 5.1 adds a BOM, and Spring Boot then
    # cannot read the first key. .NET needs an absolute path.
    $cfgPath = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($cfg)
    [System.IO.File]::WriteAllLines($cfgPath, [string[]]$lines, (New-Object System.Text.UTF8Encoding $false))
}

# Stop the running backend, switch current.jar to <Ver>, start again. Returns $true when healthy.
function Switch-To([string]$Ver) {
    $jarPath = Release-Path $Ver
    if (-not (Test-Path $jarPath)) { throw "Kept version not found: $jarPath" }
    Stop-ScheduledTask -TaskName $TaskName
    for ($i = 0; (Test-Up) -and $i -lt 30; $i++) { Start-Sleep 1 }   # wait for the old process to end
    if (Test-Up) { throw "Backend did not stop. Is another process (not task '$TaskName') using the port? Check $HealthUrl" }
    for ($i = 1; $i -le 10; $i++) {                                  # Windows may still lock the jar for a moment
        try { Copy-Item $jarPath $current -Force; break } catch { if ($i -eq 10) { throw }; Start-Sleep 1 }
    }
    Start-ScheduledTask -TaskName $TaskName
    for ($i = 0; $i -lt 120; $i++) {
        if (Test-Up) { return $true }
        # The process already ended (bad jar, bad config): fail without waiting the full time
        if ($i -ge 5 -and (Get-ScheduledTask -TaskName $TaskName).State -ne 'Running') { return $false }
        Start-Sleep 1
    }
    return $false
}

$old = Read-Mark 'current.txt'
$mode = if ($Rollback) { 'rollback' } elseif ($Version) { "version $Version" } else { "jar $Jar" }
Log "Start: $mode (current: $(if ($old) { $old } else { 'none' }))"

# Any unexpected error (throw) is also written to deploy-history.log, not only to the console,
# so people on the staging PC can see why a deploy stopped.
try {

if ($Rollback) {
    $target = Read-Mark 'previous.txt'
    if (-not $target) { throw 'No previous version to roll back to (rollback is one step only; use -Version <version> to go further back)' }
} elseif ($Version) {
    $target = $Version.Trim()
} else {
    if (-not $Jar -or -not (Test-Path $Jar)) { throw "Jar to deploy not found: $Jar" }
    $name = Split-Path $Jar -Leaf
    if ($name -notmatch '^eduhub-(.+)\.jar$') { throw "Jar name must be eduhub-<version>.jar: $name" }
    $target = $Matches[1]
    Copy-Item $Jar (Release-Path $target) -Force
}

Write-Config
if (Switch-To $target) {
    Write-Mark 'current.txt' $target
    if ($Rollback) {
        Write-Mark 'previous.txt' ''      # rollback is one step only
        Write-Mark 'broken.txt' $old
    } else {
        Write-Mark 'broken.txt' ''
        if ($old -and $old -ne $target) { Write-Mark 'previous.txt' $old }
    }
    $from = if ($old) { $old } else { 'none' }
    $tag = if ($Rollback) { ' [rollback]' } else { '' }
    Log "Deployed: $target (previous: $from)$tag"
} else {
    Write-Mark 'broken.txt' $target
    if ($old -and $old -ne $target) {
        Log "FAILED: $target did not answer $HealthUrl. Restoring $old. See $Root\logs\eduhub.log"
        if ($env:EDUHUB_JWT_SECRET -and (Test-Path "$cfg.prev")) { Copy-Item "$cfg.prev" $cfg -Force }   # old config too
        if (Switch-To $old) {
            Log "Restored: $old"
        } else {
            Log "Restored $old does not answer either. Follow the manual steps in the runbook."
        }
    } else {
        Log "FAILED: $target did not answer $HealthUrl (no previous version to restore). See $Root\logs\eduhub.log"
    }
    exit 1
}

} catch {
    Log "FAILED ($mode): $($_.Exception.Message)"
    # If we stopped the task before the error, start it again so the version in current.jar keeps serving
    if ((Test-Path $current) -and -not (Test-Up)) {
        $state = (Get-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue).State
        if ($state -and $state -ne 'Running') {
            Start-ScheduledTask -TaskName $TaskName
            Log "Started task '$TaskName' again with the existing current.jar ($(if ($old) { $old } else { 'unknown' }))"
        }
    }
    exit 1
}

# Clean up old versions: keep the newest $Keep plus the current and previous versions
$protect = @((Read-Mark 'current.txt'), (Read-Mark 'previous.txt')) | Where-Object { $_ } | ForEach-Object { "eduhub-$_.jar" }
Get-ChildItem $releases -Filter 'eduhub-*.jar' | Sort-Object LastWriteTime -Descending |
    Select-Object -Skip $Keep | Where-Object { $protect -notcontains $_.Name } | Remove-Item
