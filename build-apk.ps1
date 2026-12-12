$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$ToolDir = Join-Path $Root '.toolchain'
$JdkDir = Join-Path $ToolDir 'jdk17'
$SdkDir = Join-Path $ToolDir 'sdk'
$BuildDir = Join-Path $Root 'build'

function Find-Jdk {
    $cmd = Get-Command javac -ErrorAction SilentlyContinue
    if ($cmd) { return Split-Path -Parent (Split-Path -Parent $cmd.Source) }
    if (Test-Path $JdkDir) {
        $found = Get-ChildItem $JdkDir -Recurse -Filter 'javac.exe' -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($found) { return Split-Path -Parent (Split-Path -Parent $found.FullName) }
    }
    return $null
}

$JavaHome = Find-Jdk
if (-not $JavaHome) {
    throw "JDK 17 not found in PATH or $JdkDir. Run setup-toolchain.ps1 first."
}
$env:JAVA_HOME = $JavaHome
$env:PATH = "$JavaHome\bin;$env:PATH"

$AndroidJar = Join-Path $SdkDir 'platforms\android-35\android.jar'
$BuildTools = Join-Path $SdkDir 'build-tools\35.0.0'
if (-not (Test-Path $AndroidJar) -or -not (Test-Path $BuildTools)) {
    throw "Android SDK 35 / build-tools 35.0.0 not found in $SdkDir. Run setup-toolchain.ps1 first."
}

if (Test-Path $BuildDir) { Remove-Item $BuildDir -Recurse -Force }
New-Item -ItemType Directory -Path "$BuildDir\gen", "$BuildDir\classes", "$BuildDir\dex" -Force | Out-Null

$Aapt2 = Join-Path $BuildTools 'aapt2.exe'
$D8 = Join-Path $BuildTools 'd8.bat'
$ZipAlign = Join-Path $BuildTools 'zipalign.exe'
$ApkSigner = Join-Path $BuildTools 'apksigner.bat'

Write-Host "[1/6] Compiling Android resources with aapt2..."
& $Aapt2 compile --dir "$Root\app\src\main\res" -o "$BuildDir\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/6] Linking resources and generating R.java..."
& $Aapt2 link `
    -I $AndroidJar `
    --manifest "$Root\app\src\main\AndroidManifest.xml" `
    --java "$BuildDir\gen" `
    -o "$BuildDir\unsigned.apk" `
    "$BuildDir\res.zip" `
    --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/6] Compiling Java sources..."
$JavaFiles = @(
    Get-ChildItem "$BuildDir\gen" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
    Get-ChildItem "$Root\app\src\main\java" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName
)
& "$JavaHome\bin\javac.exe" --release 11 -encoding UTF-8 -classpath $AndroidJar -d "$BuildDir\classes" @JavaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[4/6] Converting bytecode to DEX with d8..."
$ClassFiles = Get-ChildItem "$BuildDir\classes" -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName
& $D8 --min-api 31 --lib $AndroidJar --output "$BuildDir\dex" @ClassFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[5/6] Packaging classes.dex into APK and zipaligning..."
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$BuildDir\unsigned.apk", [System.IO.Compression.ZipArchiveMode]::Update)
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$BuildDir\dex\classes.dex", "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
} finally {
    $zip.Dispose()
}

& $ZipAlign -f -p 4 "$BuildDir\unsigned.apk" "$BuildDir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[6/6] Signing APK..."
$Keystore = Join-Path $Root 'oraimo-debug.keystore'
if (-not (Test-Path $Keystore)) {
    & "$JavaHome\bin\keytool.exe" -genkeypair -v `
        -keystore $Keystore `
        -storepass android -keypass android `
        -alias oraimo3c -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=Oraimo3CPopup, OU=OpenSource, O=Local, L=Cairo, S=Cairo, C=EG"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

$OutApk = Join-Path $Root 'Oraimo3CPopup.apk'
& $ApkSigner sign --ks $Keystore --ks-pass pass:android --key-pass pass:android --out $OutApk "$BuildDir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner sign failed" }

& $ApkSigner verify --verbose $OutApk
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

$sizeKB = [Math]::Round((Get-Item $OutApk).Length / 1KB, 1)
Write-Host "SUCCESS! Built signed APK: $OutApk ($sizeKB KB)"
