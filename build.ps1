param(
 [string]$Tools = "$PSScriptRoot/../.tools",

 [switch]$VerifyOnly
)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot

$toolsPath=(Resolve-Path $Tools).Path
$env:JAVA_HOME=(Get-Item "$toolsPath/jdk*/bin/java.exe" | Select-Object -First 1).Directory.Parent.FullName
$env:Path="$env:JAVA_HOME\bin;$toolsPath\android-15;$env:Path"
$platform="$toolsPath/android-35/android.jar"
function Invoke-BuildStep {
 $program,$parameters=$args
 & $program @parameters
 if($LASTEXITCODE){throw "$program failed"}
}
$out="build/"+[guid]::NewGuid().ToString()
New-Item -ItemType Directory "$out/classes","$out/tests","$out/generated" | Out-Null
Invoke-BuildStep aapt package -m -f -M AndroidManifest.xml -S res -I $platform -J "$out/generated" -F "$out/base.apk"
$sources=(Get-ChildItem src/*.java).FullName
Invoke-BuildStep javac -encoding UTF-8 --release 8 -classpath $platform -d "$out/classes" "$out/generated/local/lstn/R.java" @sources
Invoke-BuildStep javac -encoding UTF-8 --release 8 -classpath "$out/classes" -d "$out/tests" tests/EngineTest.java
Invoke-BuildStep java -cp "$out/classes;$out/tests;$platform" local.lstn.EngineTest
Invoke-BuildStep jar cf "$out/code.jar" -C "$out/classes" .
Invoke-BuildStep d8.bat --min-api 26 --lib $platform --output $out "$out/code.jar"
Push-Location $out
try {Invoke-BuildStep aapt add base.apk classes.dex} finally {Pop-Location}
Invoke-BuildStep zipalign -f 4 "$out/base.apk" "$out/aligned.apk"
Invoke-BuildStep zipalign -c 4 "$out/aligned.apk"
if($VerifyOnly){return}
# Store the debug signing identity outside the source tree. Keep its password
# encrypted for the current Windows user and out of command-line arguments.
$key="$toolsPath/lstn-debug.jks"
$protected="$toolsPath/lstn-debug.dpapi"
if((Test-Path $key) -ne (Test-Path $protected)){
 throw 'Incomplete local signing identity. Restore the matching key and encrypted password.'
}
try {
 if(!(Test-Path $key)){
  $bytes=New-Object byte[] 32
  $rng=[Security.Cryptography.RandomNumberGenerator]::Create()
  try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
  $env:LSTN_BUILD_PASS=[Convert]::ToBase64String($bytes)
  [Array]::Clear($bytes,0,$bytes.Length)
  ConvertTo-SecureString $env:LSTN_BUILD_PASS -AsPlainText -Force | ConvertFrom-SecureString | Set-Content $protected
  Invoke-BuildStep keytool -genkeypair -keystore $key '-storepass:env' LSTN_BUILD_PASS -alias lstn -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=LSTN Debug"
 }else{
  $secret=Get-Content $protected | ConvertTo-SecureString
  $env:LSTN_BUILD_PASS=[Net.NetworkCredential]::new('',$secret).Password
 }
 Invoke-BuildStep apksigner.bat sign --ks $key --ks-pass env:LSTN_BUILD_PASS --out "$out/LSTN.apk" "$out/aligned.apk"
} finally {
 Remove-Item Env:LSTN_BUILD_PASS -ErrorAction SilentlyContinue
}
Invoke-BuildStep apksigner.bat verify --verbose "$out/LSTN.apk"
Invoke-BuildStep zipalign -c 4 "$out/LSTN.apk"
Copy-Item "$out/LSTN.apk" LSTN.apk -Force
Compress-Archive -Path src,res,tests,AndroidManifest.xml,build.ps1,README.md -DestinationPath LSTN-source.zip -Force
