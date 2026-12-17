# Runs the plain-JVM logic checks in tests\ against the classes build.ps1 made. Run build.ps1 first.
$here = Split-Path $PSScriptRoot
if (-not ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\javac.exe"))) {
    $env:JAVA_HOME = Get-ChildItem "C:\Program Files\Microsoft" -Directory -ErrorAction SilentlyContinue |
        Where-Object Name -match '^jdk-17' | Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
}
if (-not $env:JAVA_HOME) { Write-Host "FAILED: no JDK 17 found. Install Microsoft OpenJDK 17 or set JAVA_HOME."; exit 1 }
$jbin = "$env:JAVA_HOME\bin"
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$jar = "$sdk\platforms\android-34\android.jar"
$classes = "$here\build\classes"
if (-not (Test-Path "$classes\com\home\tvlauncher\Config.class")) { Write-Host "FAILED: run build.ps1 first"; exit 1 }

$out = "$here\build\tests"
Remove-Item -Recurse -Force $out -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $out | Out-Null
$srcs = Get-ChildItem -Recurse "$PSScriptRoot" -Filter *.java | ForEach-Object FullName
& "$jbin\javac.exe" -encoding UTF-8 --release 8 -classpath "$classes;$jar" -d $out $srcs
if ($LASTEXITCODE -ne 0) { Write-Host "FAILED: compiling tests"; exit 1 }
# android.jar only answers "Stub!" if called, so the checks stick to code that doesn't call Android
& "$jbin\java.exe" "-Dsrc=$here\src\com\home\tvlauncher" -classpath "$out;$classes;$jar" com.home.tvlauncher.LogicTest
if ($LASTEXITCODE -ne 0) { Write-Host "TESTS FAILED"; exit 1 }
Write-Host "TESTS PASSED"
