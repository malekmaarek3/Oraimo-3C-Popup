$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$ToolDir = Join-Path $Root '.toolchain'
$JdkDir = Join-Path $ToolDir 'jdk17'
$SdkDir = Join-Path $ToolDir 'sdk'
New-Item -ItemType Directory -Path $ToolDir -Force | Out-Null

if (-not (Test-Path $JdkDir)) {
    Write-Host "[1/3] Downloading portable Eclipse Temurin JDK 17..."
    $JdkZip = Join-Path $ToolDir 'jdk17.zip'
    Invoke-WebRequest -Uri 'https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse' -OutFile $JdkZip
    Write-Host "Extracting JDK 17..."
    Expand-Archive -Path $JdkZip -DestinationPath $JdkDir -Force
    Remove-Item $JdkZip -Force
}

$Javac = Get-ChildItem $JdkDir -Recurse -Filter 'javac.exe' | Select-Object -First 1
$JavaHome = Split-Path -Parent (Split-Path -Parent $Javac.FullName)
$env:JAVA_HOME = $JavaHome
$env:PATH = "$JavaHome\bin;$env:PATH"

$CmdToolsBin = Join-Path $SdkDir 'cmdline-tools\latest\bin\sdkmanager.bat'
if (-not (Test-Path $CmdToolsBin)) {
    Write-Host "[2/3] Downloading Android command-line tools..."
    $CmdZip = Join-Path $ToolDir 'cmdline-tools.zip'
    Invoke-WebRequest -Uri 'https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip' -OutFile $CmdZip
    $TempExtract = Join-Path $ToolDir 'cmd_tmp'
    if (Test-Path $TempExtract) { Remove-Item $TempExtract -Recurse -Force }
    Expand-Archive -Path $CmdZip -DestinationPath $TempExtract -Force
    New-Item -ItemType Directory -Path "$SdkDir\cmdline-tools" -Force | Out-Null
    Move-Item "$TempExtract\cmdline-tools" "$SdkDir\cmdline-tools\latest"
    Remove-Item $TempExtract, $CmdZip -Recurse -Force
}

Write-Host "[3/3] Installing Android SDK Platform 35 and Build-Tools 35.0.0..."
$yes = ("y`n" * 20)
$yes | & $CmdToolsBin --sdk_root=$SdkDir --licenses | Out-Null
& $CmdToolsBin --sdk_root=$SdkDir "platforms;android-35" "build-tools;35.0.0"
if ($LASTEXITCODE -ne 0) { throw "sdkmanager install failed" }
Write-Host "Toolchain ready!"
