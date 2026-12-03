# scripts/register-backend-task.ps1 - run once on the staging PC (session 07, step 7-1-3).
# Registers the Task Scheduler task that runs the EduHub backend.
#
# Admin PowerShell:
#   powershell -ExecutionPolicy Bypass -File .\scripts\register-backend-task.ps1 -Root <BACKEND_ROOT> -User <runner account>
#   -Root : same folder as the GitHub "staging" environment variable BACKEND_ROOT (outside the repository)
#   -User : the "Account" printed by step 1 of the Runner check workflow
#   -JavaExe : java.exe of JDK 21+ when java on PATH is older
#
# The task starts when the PC boots and restarts after 1 minute if it dies (up to 3 times).
# The deploy script stops (Stop-ScheduledTask) and starts (Start-ScheduledTask) this task.
#
# KEEP THIS FILE ASCII ONLY (comments too). Windows PowerShell 5.1 reads BOM-less files as the
# system code page (CP949 on Korean Windows); a Korean comment can swallow the next line of code.
param(
    [Parameter(Mandatory = $true)][string]$Root,
    [Parameter(Mandatory = $true)][string]$User,
    [string]$TaskName = 'EduHubBackend',
    [string]$JavaExe = '',
    [string]$SpringProfile = 'staging'
)
$ErrorActionPreference = 'Stop'

if (-not $JavaExe) {
    $found = Get-Command java.exe -ErrorAction SilentlyContinue
    if (-not $found) { throw 'java.exe not found on PATH. Install JDK 21 for all users or pass -JavaExe.' }
    $JavaExe = $found.Source
}

# The deployed jar is compiled for Java 21, so refuse older runtimes.
# java.specification.version is "1.8" for Java 8 and "21" for Java 21.
$spec = & cmd /c "`"$JavaExe`" -XshowSettings:properties -version 2>&1" | Select-String 'java.specification.version'
$major = 0
if ("$spec" -match '=\s*(?:1\.)?(\d+)') { $major = [int]$Matches[1] }
if ($major -lt 21) { throw "Java $major found at $JavaExe. JDK 21 or later is required." }
Write-Host "Java $major : $JavaExe"

$Root = (New-Item -ItemType Directory -Force -Path $Root).FullName
New-Item -ItemType Directory -Force -Path (Join-Path $Root 'releases'), (Join-Path $Root 'logs'), (Join-Path $Root 'config') | Out-Null

# Working directory must be $Root so Spring Boot reads $Root\config\application.properties
# (staging secrets written by the deploy script).
$argLine = "-jar `"$Root\current.jar`" --spring.profiles.active=$SpringProfile --logging.file.name=`"$Root\logs\eduhub.log`""
$action = New-ScheduledTaskAction -Execute $JavaExe -Argument $argLine -WorkingDirectory $Root
$trigger = New-ScheduledTaskTrigger -AtStartup
$settings = New-ScheduledTaskSettingsSet -ExecutionTimeLimit ([TimeSpan]::Zero) -MultipleInstances IgnoreNew `
    -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1)
$cred = Get-Credential -UserName $User -Message "Password of the account that runs the task ($User)"
Register-ScheduledTask -TaskName $TaskName -Action $action -Trigger $trigger -Settings $settings `
    -User $cred.UserName -Password $cred.GetNetworkCredential().Password -RunLevel Limited -Force | Out-Null

Write-Host "Registered task '$TaskName': $JavaExe $argLine (working directory $Root)"
Write-Host 'No jar yet: deploy the first version with deploy-backend.ps1 -Jar ... (7-2).'
Get-ScheduledTask -TaskName $TaskName | Select-Object TaskName, State
