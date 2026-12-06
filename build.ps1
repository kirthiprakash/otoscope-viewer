param(
  [string]$AndroidSdk = $env:ANDROID_HOME,
  [string]$JdkPath = $env:JAVA_HOME,
  [string]$BuildToolsVersion = '30.0.3',
  [int]$CompileSdk = 30,
  [string]$BuildToolsDirectory,
  [string]$AndroidJar
)
$ErrorActionPreference = 'Stop'
if (!$AndroidSdk) { $AndroidSdk = $env:ANDROID_SDK_ROOT }
if (!$JdkPath) { throw 'Set JAVA_HOME to a JDK 17 installation, or pass -JdkPath.' }
if (!$BuildToolsDirectory -or !$AndroidJar) {
  if (!$AndroidSdk) { throw 'Set ANDROID_HOME to your Android SDK, or pass -AndroidSdk.' }
  if (!$BuildToolsDirectory) { $BuildToolsDirectory = Join-Path $AndroidSdk "build-tools/$BuildToolsVersion" }
  if (!$AndroidJar) { $AndroidJar = Join-Path $AndroidSdk "platforms/android-$CompileSdk/android.jar" }
}
$java = $JdkPath
$bt = $BuildToolsDirectory
$android = $AndroidJar
foreach ($required in @("$java/bin/javac.exe","$java/bin/java.exe","$java/bin/keytool.exe","$java/bin/jar.exe","$bt/aapt.exe","$bt/zipalign.exe","$bt/lib/d8.jar","$bt/lib/apksigner.jar",$android)) {
  if (!(Test-Path -LiteralPath $required)) { throw "Required build tool not found: $required. See README.md." }
}
$out = Join-Path $PSScriptRoot 'build'
foreach ($name in @('classes','dex','tests')) {
  $target = [IO.Path]::GetFullPath((Join-Path $out $name))
  $boundary = [IO.Path]::GetFullPath($out) + [IO.Path]::DirectorySeparatorChar
  if (!$target.StartsWith($boundary,[StringComparison]::OrdinalIgnoreCase)) { throw 'Unexpected build directory.' }
  if (Test-Path -LiteralPath $target) { Remove-Item -LiteralPath $target -Recurse -Force }
}
New-Item -ItemType Directory -Force "$out/classes","$out/dex","$out/tests" | Out-Null
Copy-Item -LiteralPath $android -Destination "$out/android.jar" -Force
$android = Join-Path $out 'android.jar'
function Check { if ($LASTEXITCODE -ne 0) { throw "Build failed: $LASTEXITCODE" } }
$sourceFiles = @(Get-ChildItem "$PSScriptRoot/src" -Recurse -Filter '*.java' | ForEach-Object FullName)
& "$java/bin/javac.exe" -encoding UTF-8 --release 8 -classpath $android -d "$out/classes" @sourceFiles
Check
& "$java/bin/javac.exe" -encoding UTF-8 -d "$out/tests" "$PSScriptRoot/src/local/otoscope/viewer/FrameAssembler.java" "$PSScriptRoot/src/local/otoscope/viewer/CameraStream.java" "$PSScriptRoot/src/local/otoscope/viewer/AutoConnectPolicy.java" "$PSScriptRoot/test/ProtocolTest.java" "$PSScriptRoot/test/AutoConnectPolicyTest.java"
Check
& "$java/bin/java.exe" -cp "$out/tests" local.otoscope.viewer.ProtocolTest
Check
& "$java/bin/java.exe" -cp "$out/tests" local.otoscope.viewer.AutoConnectPolicyTest
Check
& "$java/bin/jar.exe" cf "$out/classes.jar" -C "$out/classes" .
Check
& "$java/bin/java.exe" -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --lib $android --min-api 29 --output "$out/dex" "$out/classes.jar"
Check
& "$bt/aapt.exe" package -f -M "$PSScriptRoot/AndroidManifest.xml" -I $android -F "$out/unsigned.apk"
Check
Push-Location "$out/dex"
try { & "$bt/aapt.exe" add "$out/unsigned.apk" classes.dex; Check } finally { Pop-Location }
& "$bt/zipalign.exe" -f 4 "$out/unsigned.apk" "$out/aligned.apk"
Check
$key = Join-Path $out 'local-signing.jks'
if (!(Test-Path $key)) {
  & "$java/bin/keytool.exe" -genkeypair -keystore $key -storepass android -keypass android -alias viewer -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=Local Otoscope Viewer'
  Check
}
& "$java/bin/java.exe" -jar "$bt/lib/apksigner.jar" sign --ks $key --ks-pass pass:android --key-pass pass:android --out "$out/otoscope-viewer.apk" "$out/aligned.apk"
Check
& "$java/bin/java.exe" -jar "$bt/lib/apksigner.jar" verify "$out/otoscope-viewer.apk"
Check
Write-Output "Built $out/otoscope-viewer.apk"
