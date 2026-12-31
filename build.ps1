# Manual Android build for zhaozhaokan (no Gradle / no AndroidX).
# Requires: JDK 17, Android SDK platform android-35, build-tools 35.0.0.
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$tc = 'E:\ds\work\toolchain'
$jdk = (Get-ChildItem "$tc\jdk" -Directory | Select-Object -First 1).FullName
if (-not $jdk) { throw 'JDK not found under E:\ds\work\toolchain\jdk' }
$sdk = "$tc\android-sdk"
$bt = "$sdk\build-tools\35.0.0"
$androidJar = "$sdk\platforms\android-35\android.jar"
if (-not (Test-Path $androidJar)) { throw "android.jar missing: $androidJar" }
$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;$bt;$env:PATH"

$out = Join-Path $root 'out'
$dist = Join-Path $root 'dist'
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force -Path $out, $dist, "$out\gen", "$out\classes", "$out\dex", "$out\res" | Out-Null

Write-Host '[1/7] aapt2 compile resources'
& "$bt\aapt2.exe" compile --dir "$root\res" -o "$out\res\compiled.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

Write-Host '[2/7] aapt2 link'
& "$bt\aapt2.exe" link -o "$out\app-base.apk" -I "$androidJar" --manifest "$root\AndroidManifest.xml" -R "$out\res\compiled.zip" --java "$out\gen" --auto-add-overlay --min-sdk-version 26 --target-sdk-version 34
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '[3/7] javac'
$sources = @()
$sources += Get-ChildItem "$root\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$sources += Get-ChildItem "$out\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& "$jdk\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -classpath "$androidJar" -d "$out\classes" $sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '[4/7] d8 -> classes.dex'
& "$jdk\bin\jar.exe" cf "$out\classes.jar" -C "$out\classes" .
& "$bt\d8.bat" --release --lib "$androidJar" --min-api 26 --output "$out\dex" "$out\classes.jar"
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }
if (-not (Test-Path "$out\dex\classes.dex")) { throw 'classes.dex missing' }

Write-Host '[5/7] pack classes.dex + zipalign'
$python = (Get-Command python -ErrorAction SilentlyContinue).Source
if (-not $python) { $python = 'C:\Users\andso\AppData\Local\Programs\Python\Python310\python.exe' }
& $python "$root\build\add_dex.py" "$out\app-base.apk" "$out\dex\classes.dex" "$out\app-unaligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'add_dex failed' }
& "$bt\zipalign.exe" -f 4 "$out\app-unaligned.apk" "$out\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Host '[6/7] sign'
$ErrorActionPreference = 'Continue'
$ks = Join-Path $root 'keystore\zhaoju.jks'
if (-not (Test-Path $ks)) {
    New-Item -ItemType Directory -Force -Path (Split-Path $ks) | Out-Null
    & "$jdk\bin\keytool.exe" -genkeypair -keystore $ks -storetype PKCS12 -alias zhaoju -keyalg RSA -keysize 2048 -validity 10000 -storepass zhaoju123456 -keypass zhaoju123456 -dname "CN=Zhaoju Player, O=ZhaojuPlayer, C=CN"
    if ($LASTEXITCODE -ne 0) { throw 'keytool failed' }
}
$manifest = Get-Content (Join-Path $root 'AndroidManifest.xml') -Raw -Encoding UTF8
$ver = ([regex]::Match($manifest, 'android:versionName="([^"]+)"')).Groups[1].Value
if (-not $ver) { $ver = '0.1.1' }
$apk = Join-Path $dist "zhaozhaokan-v$ver.apk"
& "$bt\apksigner.bat" sign --ks $ks --ks-key-alias zhaoju --ks-pass pass:zhaoju123456 --key-pass pass:zhaoju123456 --out $apk "$out\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'apksigner sign failed' }

Write-Host '[7/7] verify'
& "$bt\apksigner.bat" verify --verbose $apk | Select-Object -First 6
& "$bt\aapt.exe" dump badging $apk | Select-Object -First 6
Write-Host "APK: $apk ($([math]::Round((Get-Item $apk).Length / 1MB, 2)) MB)"
