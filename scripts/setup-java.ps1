#Requires -Version 5.1
<#
.SYNOPSIS
  Verify or guide JDK 17 (Eclipse Temurin) setup for mc-mod/.

.DESCRIPTION
  Checks that Java 17 is available, JAVA_HOME points at a JDK 17 install,
  and the Forge Gradle wrapper in mc-mod/ runs successfully.
  If Java is missing, offers to install Temurin 17 via winget.
#>
Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$RepoRoot = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$McModDir = Join-Path $RepoRoot "mc-mod"
$ExpectedMajor = 17

function Write-Step([string]$Message) {
    Write-Host "`n==> $Message" -ForegroundColor Cyan
}

function Find-TemurinJdk17 {
    $candidates = @(
        ${env:JAVA_HOME},
        "C:\Program Files\Eclipse Adoptium\jdk-17*-hotspot",
        "C:\Program Files\Java\jdk-17*"
    ) | Where-Object { $_ -and $_.Trim() -ne "" }

    foreach ($pattern in $candidates) {
        $resolved = Get-Item -Path $pattern -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending |
            Select-Object -First 1
        if ($resolved -and (Test-Path (Join-Path $resolved.FullName "bin\java.exe"))) {
            return $resolved.FullName
        }
    }
    return $null
}

function Test-JavaVersion([string]$JavaExe) {
    $output = cmd /c "`"$JavaExe`" -version 2>&1"
    return ($output -match 'version "17\.')
}

Write-Step "Checking for JDK $ExpectedMajor (Eclipse Temurin)"

$javaCmd = Get-Command java -ErrorAction SilentlyContinue
$jdkHome = Find-TemurinJdk17

if (-not $javaCmd -and -not $jdkHome) {
    Write-Host "Java not found on PATH and no Temurin 17 install detected." -ForegroundColor Yellow
    $winget = Get-Command winget -ErrorAction SilentlyContinue
    if ($winget) {
        $answer = Read-Host "Install Eclipse Temurin 17 via winget? [Y/n]"
        if ($answer -eq "" -or $answer -match '^[Yy]') {
            & winget install --id EclipseAdoptium.Temurin.17.JDK `
                --accept-package-agreements --accept-source-agreements
            $jdkHome = Find-TemurinJdk17
        }
    } else {
        Write-Host "Install JDK 17 manually — see docs/env-setup.md" -ForegroundColor Red
        exit 1
    }
}

if ($jdkHome) {
    $machineHome = [Environment]::GetEnvironmentVariable("JAVA_HOME", "Machine")
    $userHome = [Environment]::GetEnvironmentVariable("JAVA_HOME", "User")
    if ($machineHome -ne $jdkHome -and $userHome -ne $jdkHome) {
        Write-Host "Setting user JAVA_HOME -> $jdkHome"
        [Environment]::SetEnvironmentVariable("JAVA_HOME", $jdkHome, "User")
    }
    $env:JAVA_HOME = $jdkHome
    $env:Path = "$jdkHome\bin;" + $env:Path
}

$javaExe = if ($jdkHome) { Join-Path $jdkHome "bin\java.exe" } else { $javaCmd.Source }
if (-not (Test-JavaVersion $javaExe)) {
    Write-Host "Found Java, but it is not version 17. Point JAVA_HOME at Temurin 17." -ForegroundColor Red
    cmd /c "`"$javaExe`" -version 2>&1"
    exit 1
}

Write-Host "JAVA_HOME=$env:JAVA_HOME"
cmd /c "`"$javaExe`" -version 2>&1"

Write-Step "Verifying Forge Gradle wrapper in mc-mod/"
if (-not (Test-Path (Join-Path $McModDir "gradlew.bat"))) {
    Write-Host "mc-mod/gradlew.bat missing. Re-download Forge MDK — see docs/env-setup.md" -ForegroundColor Red
    exit 1
}

Push-Location $McModDir
try {
    & .\gradlew.bat --version
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}

Write-Host "`nJDK 17 and mc-mod Gradle wrapper are ready." -ForegroundColor Green
