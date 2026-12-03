# scripts/register-backend-task.ps1 — 스테이징 PC에서 사람이 한 번만 실행: 백엔드를 실행할 작업 스케줄러 작업을 등록한다 (7회차 7-1 ③)
# 관리자 PowerShell에서:
#   powershell -ExecutionPolicy Bypass -File .\scripts\register-backend-task.ps1 -Root <BACKEND_ROOT> -User <러너 서비스 계정>
# -Root는 GitHub staging 환경 변수 BACKEND_ROOT와 같은 폴더, -User는 Runner check 1단계에 찍힌 Account를 쓴다.
# PC가 켜지면 자동으로 시작하고, 죽으면 1분 뒤 다시 시작한다(3번까지). 배포 스크립트는 이 작업을 멈추고(Stop) 켠다(Start).
# 메시지는 영어로 쓴다 (Windows PowerShell 5.1이 BOM 없는 파일의 한글을 깨뜨릴 수 있다. 주석은 괜찮다)
param(
    [Parameter(Mandatory = $true)][string]$Root,           # 저장소 밖 폴더 (예: C:\eduhub-staging\backend)
    [Parameter(Mandatory = $true)][string]$User,           # self-hosted runner 서비스와 같은 계정
    [string]$TaskName = 'EduHubBackend',
    [string]$JavaExe = '',                                 # 비우면 시스템 PATH의 java.exe (JDK 21 이상)
    [string]$SpringProfile = 'staging'
)
$ErrorActionPreference = 'Stop'

if (-not $JavaExe) {
    $found = Get-Command java.exe -ErrorAction SilentlyContinue
    if (-not $found) { throw 'java.exe not found on PATH. Install JDK 21 for all users or pass -JavaExe.' }
    $JavaExe = $found.Source
}
# 배포되는 jar는 Java 21로 컴파일되므로 21 미만이면 등록하지 않는다
$spec = & cmd /c "`"$JavaExe`" -XshowSettings:properties -version 2>&1" | Select-String 'java.specification.version'
# java.specification.version: 8 이하는 "1.8", 9 이상은 "21"처럼 나온다
$major = 0
if ("$spec" -match '=\s*(?:1\.)?(\d+)') { $major = [int]$Matches[1] }
if ($major -lt 21) { throw "Java $major found at $JavaExe. JDK 21 or later is required." }

$Root = (New-Item -ItemType Directory -Force -Path $Root).FullName
New-Item -ItemType Directory -Force -Path (Join-Path $Root 'releases'), (Join-Path $Root 'logs'), (Join-Path $Root 'config') | Out-Null

# 작업 폴더를 $Root로 두어야 Spring Boot가 $Root\config\application.properties(배포가 쓰는 staging 비밀 값)를 읽는다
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
