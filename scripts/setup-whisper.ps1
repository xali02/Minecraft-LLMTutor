<#
.SYNOPSIS
    Installs whisper.cpp and a speech model for MCTutor's local voice input (Windows x64).

.DESCRIPTION
    Downloads the latest whisper.cpp Windows release (whisper-bin-x64.zip) from GitHub and a ggml
    model from Hugging Face into <config>/mctutor/whisper, where the Voice settings page looks by
    default (whisper-cli.exe and ggml-base.bin).

.PARAMETER Model
    Model name: tiny, base, small (multilingual) or tiny.en, base.en, small.en (English only).
    base is about 140 MB and transcribes a 10-second clip in a second or two on a modern CPU.

.PARAMETER ConfigDir
    The game's config folder. Defaults to the dev runtime: mc-mod/run/config.

.EXAMPLE
    .\scripts\setup-whisper.ps1
    .\scripts\setup-whisper.ps1 -Model small -ConfigDir "$env:APPDATA\.minecraft\config"
#>
param(
    [ValidateSet('tiny', 'base', 'small', 'tiny.en', 'base.en', 'small.en')]
    [string]$Model = 'base',
    [string]$ConfigDir = (Join-Path $PSScriptRoot '..\mc-mod\run\config')
)

$ErrorActionPreference = 'Stop'
$dest = Join-Path $ConfigDir 'mctutor\whisper'
New-Item -ItemType Directory -Force $dest | Out-Null

$exe = Join-Path $dest 'whisper-cli.exe'
if (Test-Path $exe) {
    Write-Host "whisper.cpp already installed: $exe"
} else {
    Write-Host 'Looking up the latest whisper.cpp release...'
    $release = Invoke-RestMethod -Uri 'https://api.github.com/repos/ggml-org/whisper.cpp/releases/latest' `
        -Headers @{ 'User-Agent' = 'mctutor-setup' }
    $asset = $release.assets | Where-Object { $_.name -eq 'whisper-bin-x64.zip' } | Select-Object -First 1
    if (-not $asset) { throw "No whisper-bin-x64.zip in release $($release.tag_name)" }
    $zip = Join-Path $env:TEMP 'mctutor-whisper-bin-x64.zip'
    $unpacked = Join-Path $env:TEMP 'mctutor-whisper-bin-x64'
    Write-Host "Downloading $($asset.name) ($([math]::Round($asset.size / 1MB, 1)) MB) from $($release.tag_name)..."
    Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $zip
    if (Test-Path $unpacked) { Remove-Item -Recurse -Force $unpacked }
    Expand-Archive -Path $zip -DestinationPath $unpacked
    $cli = Get-ChildItem -Path $unpacked -Recurse -Filter 'whisper-cli.exe' | Select-Object -First 1
    if (-not $cli) { throw 'whisper-cli.exe not found in the release archive' }
    # The program needs the DLLs next to it.
    Copy-Item -Path (Join-Path $cli.DirectoryName '*') -Destination $dest -Recurse -Force
    Remove-Item -Force $zip
    Remove-Item -Recurse -Force $unpacked
    Write-Host "Installed whisper.cpp to $dest"
}

$modelFile = Join-Path $dest "ggml-$Model.bin"
if (Test-Path $modelFile) {
    Write-Host "Model already present: $modelFile"
} else {
    $url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-$Model.bin"
    Write-Host "Downloading model ggml-$Model.bin..."
    Invoke-WebRequest -Uri $url -OutFile $modelFile
    Write-Host "Saved $modelFile"
}

if ($Model -ne 'base') {
    Write-Host "Set 'Model file' on the Voice settings page to mctutor/whisper/ggml-$Model.bin"
}
Write-Host 'Done. In game: settings (K) > Voice > Speech-to-text: local.'
