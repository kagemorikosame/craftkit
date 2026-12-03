# CraftKit installer (Windows PowerShell).
# Builds CraftKit from source, installs it into the local Maven repository (%USERPROFILE%\.m2)
# and copies the `craftkit` CLI to %USERPROFILE%\.craftkit\cli.
# Arguments are passed to the CLI once it is installed, so one line can install CraftKit
# and create a workspace:
#
#   irm https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.ps1 | iex
#   & ([scriptblock]::Create((irm https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.ps1))) new my-server
#   $env:CRAFTKIT_VERSION = "v0.5.0"; .\install.ps1
#
# If the requested version is already installed the build is skipped ($env:CRAFTKIT_FORCE = "1" rebuilds).
$ErrorActionPreference = "Stop"
$CliArgs = @($args)

# Runs a native command and returns stdout + stderr as text. Windows PowerShell 5.1 turns redirected
# stderr into errors, which "Stop" would make fatal, so relax the preference for this call only.
function Get-NativeOutput([string]$Command, [string[]]$Arguments) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try { return (& $Command @Arguments 2>&1 | Out-String) } finally { $ErrorActionPreference = $previous }
}

$Version = if ($env:CRAFTKIT_VERSION) { $env:CRAFTKIT_VERSION } else { "v0.5.0" }
$PlainVersion = $Version -replace '^v', ''
$HomeDir = if ($env:CRAFTKIT_HOME) { $env:CRAFTKIT_HOME } else { Join-Path $env:USERPROFILE ".craftkit" }
$Repo = if ($env:CRAFTKIT_REPO) { $env:CRAFTKIT_REPO } else { "https://github.com/kagemorikosame/craftkit.git" }
$Src = Join-Path $HomeDir "src"
$Cli = Join-Path $HomeDir "cli"
$Bin = Join-Path $Cli "bin"
$Exe = Join-Path $Bin "craftkit.bat"
$M2Marker = Join-Path $env:USERPROFILE ".m2\repository\io\github\kagemorikosame\craftkit\runtime\$PlainVersion"

if (-not (Get-Command git -ErrorAction SilentlyContinue)) { throw "git is required" }
# CraftKit 0.4.x targets Minecraft 1.21.11 / JDK 21; 0.5+ targets Minecraft 26.x / JDK 25.
$JavaRequired = if ($Version -match '^v?0\.4\.') { 21 } else { 25 }
# Gradle and the craftkit launcher use JAVA_HOME when it is set, so check that JDK.
if ($env:JAVA_HOME) {
    $Java = Join-Path $env:JAVA_HOME "bin\java.exe"; $JavaFrom = "JAVA_HOME=$env:JAVA_HOME"
} else {
    $Java = "java"; $JavaFrom = "java on PATH"
}
if (-not (Get-Command $Java -ErrorAction SilentlyContinue)) { throw "JDK $JavaRequired+ is required ($JavaFrom not found)" }
$JavaSpec = (Get-NativeOutput $Java @("-XshowSettings:properties", "-version")) -split "`n" |
    Where-Object { $_ -match 'java\.specification\.version = (\d+)' } | ForEach-Object { [int]$Matches[1] } |
    Select-Object -First 1
if ($JavaSpec -and $JavaSpec -lt $JavaRequired) {
    throw "CraftKit $Version requires JDK $JavaRequired+ (found $JavaSpec via $JavaFrom)"
}

$Installed = $null
if ((Test-Path $Exe) -and (Test-Path $M2Marker)) {
    $line = Get-NativeOutput $Exe @("--version")
    if ($line -match 'CraftKit (\S+)') { $Installed = $Matches[1] }
}

if ($env:CRAFTKIT_FORCE -ne "1" -and $Installed -eq $PlainVersion) {
    Write-Host "CraftKit $Version is already installed."
} else {
    New-Item -ItemType Directory -Force -Path $HomeDir | Out-Null
    if (Test-Path (Join-Path $Src ".git")) {
        Write-Host "Updating CraftKit sources ($Version)..."
        git -C $Src fetch --quiet --tags origin
        if ($LASTEXITCODE -ne 0) { throw "git fetch failed" }
        git -c advice.detachedHead=false -C $Src checkout --quiet $Version
    } else {
        Write-Host "Downloading CraftKit $Version..."
        git -c advice.detachedHead=false clone --quiet --branch $Version --depth 1 $Repo $Src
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

    if (Test-Path $Cli) { Remove-Item -Recurse -Force $Cli }
    Copy-Item -Recurse (Join-Path $Src "cli\build\install\craftkit") $Cli
    Write-Host "CraftKit $Version installed."
}

if ($CliArgs.Count -gt 0) {
    Write-Host ""
    & $Exe @CliArgs
    if ($LASTEXITCODE -ne 0) { throw "craftkit $($CliArgs -join ' ') failed" }
}

$userPath = [Environment]::GetEnvironmentVariable("Path", "User")
if ($userPath -notlike "*$Bin*") {
    Write-Host ""
    Write-Host "Add the CLI to your PATH (new terminals pick it up):"
    Write-Host "  [Environment]::SetEnvironmentVariable('Path', `"$Bin;`" + [Environment]::GetEnvironmentVariable('Path','User'), 'User')"
}
if ($CliArgs.Count -eq 0) { Write-Host "Then run: craftkit doctor" }
