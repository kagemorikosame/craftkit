# CraftKit installer (Windows PowerShell).
# Builds CraftKit from source, installs it into the local Maven repository (%USERPROFILE%\.m2)
# and copies the `craftkit` CLI to %USERPROFILE%\.craftkit\cli.
#
#   irm https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.ps1 | iex
#   $env:CRAFTKIT_VERSION = "v0.4.0"; .\install.ps1
$ErrorActionPreference = "Stop"

$Version = if ($env:CRAFTKIT_VERSION) { $env:CRAFTKIT_VERSION } else { "v0.4.0" }
$HomeDir = if ($env:CRAFTKIT_HOME) { $env:CRAFTKIT_HOME } else { Join-Path $env:USERPROFILE ".craftkit" }
$Repo = if ($env:CRAFTKIT_REPO) { $env:CRAFTKIT_REPO } else { "https://github.com/kagemorikosame/craftkit.git" }
$Src = Join-Path $HomeDir "src"

if (-not (Get-Command git -ErrorAction SilentlyContinue)) { throw "git is required" }
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw "JDK 21+ is required (java not found)" }

New-Item -ItemType Directory -Force -Path $HomeDir | Out-Null
if (Test-Path (Join-Path $Src ".git")) {
    Write-Host "Updating CraftKit sources ($Version)..."
    git -C $Src fetch --quiet --tags origin
    git -C $Src checkout --quiet $Version
} else {
    Write-Host "Downloading CraftKit $Version..."
    git clone --quiet --branch $Version --depth 1 $Repo $Src
}
if ($LASTEXITCODE -ne 0) { throw "git failed" }

Write-Host "Building and installing into ~/.m2 (first run downloads Gradle and dependencies)..."
Push-Location $Src
try {
    & .\gradlew.bat --quiet publishToMavenLocal :cli:installDist
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
} finally {
    Pop-Location
}

$Cli = Join-Path $HomeDir "cli"
if (Test-Path $Cli) { Remove-Item -Recurse -Force $Cli }
Copy-Item -Recurse (Join-Path $Src "cli\build\install\craftkit") $Cli

$Bin = Join-Path $Cli "bin"
Write-Host ""
Write-Host "CraftKit $Version installed."
$userPath = [Environment]::GetEnvironmentVariable("Path", "User")
if ($userPath -notlike "*$Bin*") {
    Write-Host "Add the CLI to your PATH (new terminals pick it up):"
    Write-Host "  [Environment]::SetEnvironmentVariable('Path', `"$Bin;`" + [Environment]::GetEnvironmentVariable('Path','User'), 'User')"
}
Write-Host "Then run: craftkit doctor"
